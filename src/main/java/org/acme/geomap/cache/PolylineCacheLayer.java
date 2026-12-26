package org.acme.geomap.cache;

import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.NotFoundException;

import org.acme.geomap.dto.PolylineRequest;
import org.acme.geomap.entity.Polyline;
import org.acme.geomap.entity.Vertex;
import org.acme.geomap.repository.PolylineRepository;

import io.quarkus.cache.CacheInvalidate;
import io.quarkus.cache.CacheInvalidateAll;
import io.quarkus.cache.CacheKey;
import io.quarkus.cache.CacheResult;
import io.quarkus.hibernate.reactive.panache.Panache;
import io.quarkus.panache.common.Sort;
import io.smallrye.mutiny.Uni;

/**
 * Кэш-слой для {@link Polyline}.
 */
@ApplicationScoped
public class PolylineCacheLayer {

    /** Порог сравнения координат вершин при нормализации. */
    private static final double EPS = 1e-6;

    /** Репозиторий для доступа к таблице {@code geomap.polyline}. */
    @Inject
    PolylineRepository repository;

    /** Список всех линий. Кэшируется целиком. */
    @CacheResult(cacheName = "polylines")
    public Uni<List<Polyline>> list() {
        return Panache.withSession(() ->
                repository.findAll(Sort.by("name")).list());
    }

    /** Одна линия по id. */
    @CacheResult(cacheName = "polyline")
    public Uni<Polyline> get(Long id) {
        return Panache.withSession(() -> repository.findById(id));
    }

    /** Создание линии. */
    @CacheInvalidateAll(cacheName = "polylines")
    @CacheInvalidateAll(cacheName = "overview")
    public Uni<Polyline> create(PolylineRequest req) {
        return Panache.withTransaction(() -> {
            Polyline p = new Polyline();
            apply(p, req);
            return repository.persist(p).replaceWith(p);
        });
    }

    /**
     * Пакетное создание линий (для импорта DXF).
     * Выполняется в одной транзакции; кэш списка линий сбрасывается один раз.
     *
     * <p>На пустом списке возвращает пустой список, не вызывая
     * {@code persist(Iterable)} — иначе Panache падает с
     * {@code IllegalArgumentException: The Uni set is empty}.
     *
     * @param requests список запросов
     * @return созданные сущности (пустой список, если {@code requests} пуст)
     */
    @CacheInvalidateAll(cacheName = "polylines")
    @CacheInvalidateAll(cacheName = "overview")
    public Uni<List<Polyline>> createBatch(List<PolylineRequest> requests) {
        if (requests == null || requests.isEmpty()) {
            return Uni.createFrom().item(List.of());
        }
        return Panache.withTransaction(() -> {
            List<Polyline> entities = requests.stream()
                    .map(req -> {
                        Polyline p = new Polyline();
                        apply(p, req);
                        return p;
                    })
                    .toList();
            return repository.persist(entities).replaceWith(entities);
        });
    }

    /** Обновление линии. */
    @CacheInvalidateAll(cacheName = "polylines")
    @CacheInvalidateAll(cacheName = "overview")
    @CacheInvalidate(cacheName = "polyline")
    public Uni<Polyline> update(@CacheKey Long id, PolylineRequest req) {
        return Panache.withTransaction(() ->
                repository.findById(id)
                        .onItem().ifNull()
                        .failWith(() -> new NotFoundException("Polyline " + id + " not found"))
                        .invoke(p -> apply(p, req)));
    }

    /** Удаление линии. */
    @CacheInvalidateAll(cacheName = "polylines")
    @CacheInvalidateAll(cacheName = "overview")
    @CacheInvalidate(cacheName = "polyline")
    public Uni<Void> delete(@CacheKey Long id) {
        return Panache.withTransaction(() ->
                repository.findById(id)
                        .onItem().ifNull()
                        .failWith(() -> new NotFoundException("Polyline " + id + " not found"))
                        .chain(repository::delete));
    }

    /** Переносит поля из запроса в сущность. */
    private void apply(Polyline p, PolylineRequest req) {
        p.name = req.name();
        p.description = req.description();
        p.closed = Boolean.TRUE.equals(req.closed());
        p.vertices = normalizeVertices(
                req.vertices().stream()
                        .map(v -> new Vertex(v.x(), v.y(), v.z()))
                        .toList(),
                p.closed
        );
        p.style = req.style();
    }

    /**
     * Для замкнутого контура убирает последнюю вершину, если она
     * совпадает с первой.
     */
    private List<Vertex> normalizeVertices(List<Vertex> vertices, boolean closed) {
        if (!closed || vertices.size() < 2) {
            return vertices;
        }
        Vertex first = vertices.get(0);
        Vertex last = vertices.get(vertices.size() - 1);
        if (sameVertex(first, last)) {
            return vertices.subList(0, vertices.size() - 1);
        }
        return vertices;
    }

    private boolean sameVertex(Vertex a, Vertex b) {
        return Math.abs(a.x() - b.x()) < EPS
                && Math.abs(a.y() - b.y()) < EPS
                && Math.abs(a.z() - b.z()) < EPS;
    }
}