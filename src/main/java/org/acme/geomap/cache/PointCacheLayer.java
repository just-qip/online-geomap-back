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
 *
 * <p>Чтение обёрнуто в {@link Panache#withSession}, запись — в
 * {@link Panache#withTransaction}. Это гарантирует наличие активной
 * сессии/транзакции независимо от контекста вызова и корректную работу
 * кэширующих аннотаций.
 */
@ApplicationScoped
public class PointCacheLayer {

    /** Репозиторий для доступа к таблице {@code geomap.point}. */
    @Inject
    PointRepository repository;

    // ---------- READ (withSession) ----------

    /**
     * Точки в тайле. Кэшируется по ключу {@code (tileX, tileY)} в кэше
     * {@code points-tile} — детерминированный ключ, высокая hit rate.
     *
     * @param tileX номер тайла по X
     * @param tileY номер тайла по Y
     * @return список точек тайла
     */
    @CacheResult(cacheName = "points-tile")
    public Uni<List<Point>> byTile(int tileX, int tileY) {
        return Panache.withSession(() ->
                repository.findByTile(tileX, tileY));
    }

    /**
     * Точки в bbox. Не кэшируется: ключ — произвольный прямоугольник,
     * hit rate был бы низким. Использует индекс {@code idx_point_xy}.
     *
     * @param minX  минимальная X
     * @param maxX  максимальная X
     * @param minY  минимальная Y
     * @param maxY  максимальная Y
     * @param limit максимальное число точек
     * @return список точек в bbox
     */
    public Uni<List<Point>> byBbox(double minX, double maxX,
                                   double minY, double maxY,
                                   int limit) {
        return Panache.withSession(() ->
                repository.findByBbox(minX, maxX, minY, maxY, limit));
    }

    /**
     * Количество точек в bbox.
     *
     * @param minX минимальная X
     * @param maxX максимальная X
     * @param minY минимальная Y
     * @param maxY максимальная Y
     * @return количество точек
     */
    public Uni<Long> countByBbox(double minX, double maxX,
                                 double minY, double maxY) {
        return Panache.withSession(() ->
                repository.countByBbox(minX, maxX, minY, maxY));
    }

    /**
     * Одна точка по id. Кэшируется по ключу {@code id} в кэше {@code point}.
     *
     * @param id первичный ключ
     * @return точка или {@code null}, если не найдена (404 обрабатывает сервис)
     */
    @CacheResult(cacheName = "point")
    public Uni<Point> get(Long id) {
        return Panache.withSession(() ->
                repository.findById(id));
    }

    // ---------- WRITE (withTransaction) ----------

    /**
     * Создание точки. Сбрасывает весь кэш тайлов, так как новая точка могла
     * попасть в любой тайл.
     *
     * @param req валидированный запрос
     * @return созданная точка
     */
    @CacheInvalidateAll(cacheName = "points-tile")
    public Uni<Point> create(PointRequest req) {
        return Panache.withTransaction(() -> {
            Point p = new Point();
            apply(p, req);
            return repository.persist(p).replaceWith(p);
        });
    }

    /**
     * Обновление точки. Сбрасывает кэш всех тайлов и кэш конкретной точки по id.
     *
     * @param id  первичный ключ
     * @param req валидированный запрос
     * @return обновлённая точка
     */
    @CacheInvalidateAll(cacheName = "points-tile")
    @CacheInvalidate(cacheName = "point")
    public Uni<Point> update(@CacheKey Long id, PointRequest req) {
        return Panache.withTransaction(() ->
                repository.findById(id)
                        .onItem().ifNull()
                        .failWith(() -> new NotFoundException("Point " + id + " not found"))
                        .invoke(p -> apply(p, req)));
    }

    /**
     * Удаление точки. Сбрасывает кэш всех тайлов и кэш конкретной точки по id.
     *
     * @param id первичный ключ
     * @return {@code Uni<Void>} — сигнал завершения
     */
    @CacheInvalidateAll(cacheName = "points-tile")
    @CacheInvalidate(cacheName = "point")
    public Uni<Void> delete(@CacheKey Long id) {
        return Panache.withTransaction(() ->
                repository.findById(id)
                        .onItem().ifNull()
                        .failWith(() -> new NotFoundException("Point " + id + " not found"))
                        .chain(repository::delete));
    }

    // ---------- helpers ----------

    /**
     * Переносит поля из запроса в сущность.
     *
     * @param p   сущность (новая или из БД)
     * @param req запрос
     */
    private void apply(Point p, PointRequest req) {
        p.number = req.number();
        p.name = req.name();
        p.description = req.description();
        p.x = req.x();
        p.y = req.y();
    }
}