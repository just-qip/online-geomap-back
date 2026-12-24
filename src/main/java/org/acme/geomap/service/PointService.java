package org.acme.geomap.service;

import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.NotFoundException;

import org.acme.geomap.cache.PointCacheLayer;
import org.acme.geomap.dto.PointDto;
import org.acme.geomap.dto.PointRequest;

import io.smallrye.mutiny.Uni;

/**
 * Сервисный слой для работы с точками.
 *
 * <p>Отвечает за маппинг сущностей в DTO и обработку ошибок. Все запросы
 * к БД идут через {@link PointCacheLayer}.
 */
@ApplicationScoped
public class PointService {

    /** Лимит по умолчанию для bbox-запросов. */
    public static final int DEFAULT_BBOX_LIMIT = 5000;

    /** Максимальный лимит для bbox-запросов (защита от перегрузки). */
    public static final int MAX_BBOX_LIMIT = 10000;

    /** Кэш-слой — единственная точка доступа к БД. */
    @Inject
    PointCacheLayer cache;

    /**
     * Точки в тайле.
     *
     * @param tx номер тайла по X
     * @param ty номер тайла по Y
     * @return список DTO
     */
    public Uni<List<PointDto>> byTile(int tx, int ty) {
        return cache.byTile(tx, ty)
                .map(list -> list.stream().map(PointDto::from).toList());
    }

    /**
     * Точки в bbox (viewport).
     *
     * @param minX  минимальная X
     * @param maxX  максимальная X
     * @param minY  минимальная Y
     * @param maxY  максимальная Y
     * @param limit лимит; будет приведён к [{@code 1}, {@link #MAX_BBOX_LIMIT}]
     * @return список DTO
     */
    public Uni<List<PointDto>> byBbox(double minX, double maxX,
                                      double minY, double maxY,
                                      int limit) {
        int effectiveLimit = Math.min(Math.max(limit, 1), MAX_BBOX_LIMIT);
        return cache.byBbox(minX, maxX, minY, maxY, effectiveLimit)
                .map(list -> list.stream().map(PointDto::from).toList());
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
        return cache.countByBbox(minX, maxX, minY, maxY);
    }

    /**
     * Одна точка по id.
     *
     * @param id первичный ключ
     * @return DTO
     * @throws NotFoundException если точки нет
     */
    public Uni<PointDto> get(Long id) {
        return cache.get(id)
                .onItem().ifNull()
                .failWith(() -> new NotFoundException("Point " + id + " not found"))
                .map(PointDto::from);
    }

    /**
     * Создание точки.
     *
     * @param req валидированный запрос
     * @return DTO созданной точки
     */
    public Uni<PointDto> create(PointRequest req) {
        return cache.create(req).map(PointDto::from);
    }

    /**
     * Обновление точки.
     *
     * @param id  первичный ключ
     * @param req валидированный запрос
     * @return DTO обновлённой точки
     * @throws NotFoundException если точки нет
     */
    public Uni<PointDto> update(Long id, PointRequest req) {
        return cache.update(id, req).map(PointDto::from);
    }

    /**
     * Удаление точки.
     *
     * @param id первичный ключ
     * @return {@code Uni<Void>}
     * @throws NotFoundException если точки нет
     */
    public Uni<Void> delete(Long id) {
        return cache.delete(id);
    }
}