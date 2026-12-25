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
 * Кэш-слой для {@link Polyline}. Аналогичен {@code PointCacheLayer}.
 */
@ApplicationScoped
public class PolylineCacheLayer {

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
    public Uni<Polyline> create(PolylineRequest req) {
        return Panache.withTransaction(() -> {
            Polyline p = new Polyline();
            apply(p, req);
            return repository.persist(p).replaceWith(p);
        });
    }

    /** Обновление линии. */
    @CacheInvalidateAll(cacheName = "polylines")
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
        p.vertices = req.vertices().stream()
                .map(v -> new Vertex(v.x(), v.y(), v.z()))
                .toList();
        p.style = req.style();
    }
}