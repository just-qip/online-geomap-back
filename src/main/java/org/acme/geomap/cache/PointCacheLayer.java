package org.acme.geomap.cache;

import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.NotFoundException;

import org.acme.geomap.dto.PointRequest;
import org.acme.geomap.entity.Point;
import org.acme.geomap.repository.PointRepository;

import io.quarkus.cache.CacheInvalidate;
import io.quarkus.cache.CacheInvalidateAll;
import io.quarkus.cache.CacheKey;
import io.quarkus.cache.CacheResult;
import io.quarkus.hibernate.reactive.panache.Panache;
import io.quarkus.panache.common.Sort;
import io.smallrye.mutiny.Uni;

/**
 * Единственная точка доступа к БД для сущности {@link Point}.
 */
@ApplicationScoped
public class PointCacheLayer {

    /** Репозиторий для доступа к таблице {@code geomap.point}. */
    @Inject
    PointRepository repository;

    // ---------- READ (withSession) ----------

    @CacheResult(cacheName = "points-tile")
    public Uni<List<Point>> byTile(int tileX, int tileY) {
        return Panache.withSession(() -> repository.findByTile(tileX, tileY));
    }

    public Uni<List<Point>> byBbox(double minX, double maxX,
                                   double minY, double maxY,
                                   int limit) {
        return Panache.withSession(() ->
                repository.findByBbox(minX, maxX, minY, maxY, limit));
    }

    public Uni<Long> countByBbox(double minX, double maxX,
                                 double minY, double maxY) {
        return Panache.withSession(() ->
                repository.countByBbox(minX, maxX, minY, maxY));
    }

    /** Статистика по тайлам: границы и количество точек (для обзора карты). */
    public Uni<List<Object[]>> tileStats() {
        return Panache.withSession(() -> repository.tileStats());
    }

    /** Общие границы всех точек (для обзора карты). */
    public Uni<Object[]> bounds() {
        return Panache.withSession(() -> repository.bounds());
    }

    @CacheResult(cacheName = "point")
    public Uni<Point> get(Long id) {
        return Panache.withSession(() -> repository.findById(id));
    }

    // ---------- WRITE (withTransaction) ----------

    @CacheInvalidateAll(cacheName = "points-tile")
    @CacheInvalidateAll(cacheName = "overview")
    public Uni<Point> create(PointRequest req) {
        return Panache.withTransaction(() -> {
            Point p = new Point();
            apply(p, req);
            return repository.persist(p).replaceWith(p);
        });
    }

    /**
     * Пакетное создание точек (для импорта DXF).
     * Выполняется в одной транзакции; кэш списка тайлов сбрасывается один раз.
     *
     * <p>На пустом списке возвращает пустой список, не вызывая
     * {@code persist(Iterable)} — иначе Panache падает с
     * {@code IllegalArgumentException: The Uni set is empty}.
     *
     * @param requests список запросов
     * @return созданные сущности (пустой список, если {@code requests} пуст)
     */
    @CacheInvalidateAll(cacheName = "points-tile")
    @CacheInvalidateAll(cacheName = "overview")
    public Uni<List<Point>> createBatch(List<PointRequest> requests) {
        if (requests == null || requests.isEmpty()) {
            return Uni.createFrom().item(List.of());
        }
        return Panache.withTransaction(() -> {
            List<Point> entities = requests.stream()
                    .map(req -> {
                        Point p = new Point();
                        apply(p, req);
                        return p;
                    })
                    .toList();
            return repository.persist(entities).replaceWith(entities);
        });
    }

    @CacheInvalidateAll(cacheName = "points-tile")
    @CacheInvalidateAll(cacheName = "overview")
    @CacheInvalidate(cacheName = "point")
    public Uni<Point> update(@CacheKey Long id, PointRequest req) {
        return Panache.withTransaction(() ->
                repository.findById(id)
                        .onItem().ifNull()
                        .failWith(() -> new NotFoundException("Point " + id + " not found"))
                        .invoke(p -> apply(p, req)));
    }

    @CacheInvalidateAll(cacheName = "points-tile")
    @CacheInvalidateAll(cacheName = "overview")
    @CacheInvalidate(cacheName = "point")
    public Uni<Void> delete(@CacheKey Long id) {
        return Panache.withTransaction(() ->
                repository.findById(id)
                        .onItem().ifNull()
                        .failWith(() -> new NotFoundException("Point " + id + " not found"))
                        .chain(repository::delete));
    }

    // ---------- helpers ----------

    private void apply(Point p, PointRequest req) {
        p.number = req.number();
        p.name = req.name();
        p.description = req.description();
        p.x = req.x();
        p.y = req.y();
        p.z = req.z();
    }
}