package org.acme.geomap.service;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.acme.geomap.cache.AnnotationCacheLayer;
import org.acme.geomap.cache.PointCacheLayer;
import org.acme.geomap.cache.PolylineCacheLayer;
import org.acme.geomap.cache.RasterImageCacheLayer;
import org.acme.geomap.dto.BoundsDto;
import org.acme.geomap.dto.OverviewDto;
import org.acme.geomap.dto.TileDensityDto;
import org.acme.geomap.entity.Polyline;
import org.acme.geomap.entity.RasterImage;
import org.acme.geomap.entity.Vertex;

import io.quarkus.cache.CacheResult;
import io.smallrye.mutiny.Uni;
import io.smallrye.mutiny.infrastructure.Infrastructure;

/**
 * Обзорная информация для первой отрисовки карты.
 *
 * <p>Вычисляет тайлы с наибольшей плотностью объектов (точки и линии) и
 * общие границы всех данных, чтобы фронтенд начал отрисовку с самого
 * плотного тайла и выбрал подходящий масштаб.
 */
@ApplicationScoped
public class OverviewService {

    /** Размер тайла в геодезических единицах (см. миграцию V3). */
    public static final int TILE_SIZE = 1000;

    /** Лимит топа тайлов по умолчанию. */
    public static final int DEFAULT_TOP_TILES = 10;

    /** Максимальный лимит топа тайлов. */
    public static final int MAX_TOP_TILES = 100;

    /** Кэш-слой точек. */
    @Inject
    PointCacheLayer pointCache;

    /** Кэш-слой линий. */
    @Inject
    PolylineCacheLayer polylineCache;

    /** Кэш-слой текстовых надписей. */
    @Inject
    AnnotationCacheLayer annotationCache;

    /** Кэш-слой растровых подложек. */
    @Inject
    RasterImageCacheLayer rasterCache;

    /**
     * Обзорная информация.
     *
     * @param limit сколько самых плотных тайлов вернуть; приводится к [{@code 1}, {@link #MAX_TOP_TILES}]
     * @return DTO обзора
     */
    @CacheResult(cacheName = "overview")
    public Uni<OverviewDto> overview(int limit) {
        int effectiveLimit = Math.min(Math.max(limit, 1), MAX_TOP_TILES);
        Uni<List<Object[]>> tileStats = pointCache.tileStats();
        Uni<Object[]> pointBounds = pointCache.bounds();
        Uni<List<Polyline>> polylines = polylineCache.list();
        Uni<Object[]> annotationBounds = annotationCache.bounds();
        Uni<List<RasterImage>> rasters = rasterCache.list();

        return Uni.combine().all().unis(tileStats, pointBounds, polylines,
                        annotationBounds, rasters)
                .asTuple()
                .emitOn(Infrastructure.getDefaultWorkerPool())
                .map(tuple -> build(
                        tuple.getItem1(), tuple.getItem2(), tuple.getItem3(),
                        tuple.getItem4(), tuple.getItem5(), effectiveLimit));
    }

    private OverviewDto build(List<Object[]> tileStats,
                              Object[] pointBounds,
                              List<Polyline> polylines,
                              Object[] annotationBounds,
                              List<RasterImage> rasters,
                              int limit) {
        Map<TileKey, long[]> density = new HashMap<>();
        Map<TileKey, double[]> tileDataBounds = new HashMap<>();

        long totalPoints = 0;
        for (Object[] row : tileStats) {
            int tileX = ((Number) row[0]).intValue();
            int tileY = ((Number) row[1]).intValue();
            double minX = ((Number) row[2]).doubleValue();
            double maxX = ((Number) row[3]).doubleValue();
            double minY = ((Number) row[4]).doubleValue();
            double maxY = ((Number) row[5]).doubleValue();
            long count = ((Number) row[6]).longValue();
            totalPoints += count;
            TileKey key = new TileKey(tileX, tileY);
            density.computeIfAbsent(key, k -> new long[2])[0] = count;
            tileDataBounds.put(key, new double[]{minX, maxX, minY, maxY});
        }

        // Границы по линиям считаем в этом же проходе.
        Double polyMinX = null;
        Double polyMaxX = null;
        Double polyMinY = null;
        Double polyMaxY = null;

        for (Polyline polyline : polylines) {
            if (polyline.vertices == null || polyline.vertices.isEmpty()) {
                continue;
            }
            double minX = Double.POSITIVE_INFINITY;
            double maxX = Double.NEGATIVE_INFINITY;
            double minY = Double.POSITIVE_INFINITY;
            double maxY = Double.NEGATIVE_INFINITY;
            for (Vertex v : polyline.vertices) {
                if (!Double.isFinite(v.x()) || !Double.isFinite(v.y())) {
                    continue; // пропускаем недопустимые вершины (NaN/Infinity)
                }
                minX = Math.min(minX, v.x());
                maxX = Math.max(maxX, v.x());
                minY = Math.min(minY, v.y());
                maxY = Math.max(maxY, v.y());
            }
            if (minX == Double.POSITIVE_INFINITY) {
                continue; // все вершины недопустимы
            }
            polyMinX = min(polyMinX, minX);
            polyMaxX = max(polyMaxX, maxX);
            polyMinY = min(polyMinY, minY);
            polyMaxY = max(polyMaxY, maxY);

            int tileXMin = tile(minX);
            int tileXMax = tile(maxX);
            int tileYMin = tile(minY);
            int tileYMax = tile(maxY);
            for (int tx = tileXMin; tx <= tileXMax; tx++) {
                for (int ty = tileYMin; ty <= tileYMax; ty++) {
                    TileKey key = new TileKey(tx, ty);
                    density.computeIfAbsent(key, k -> new long[2])[1]++;

                    // Границы данных внутри тайла — пересечение с полилинией,
                    // обрезанное по границам тайла.
                    double tileMinX = tx * (double) TILE_SIZE;
                    double tileMaxX = (tx + 1) * (double) TILE_SIZE;
                    double tileMinY = ty * (double) TILE_SIZE;
                    double tileMaxY = (ty + 1) * (double) TILE_SIZE;
                    double[] b = tileDataBounds.computeIfAbsent(key, k -> new double[]{
                            Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY,
                            Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY});
                    b[0] = Math.min(b[0], Math.max(minX, tileMinX));
                    b[1] = Math.max(b[1], Math.min(maxX, tileMaxX));
                    b[2] = Math.min(b[2], Math.max(minY, tileMinY));
                    b[3] = Math.max(b[3], Math.min(maxY, tileMaxY));
                }
            }
        }

        // Границы по растровым подложкам (их немного — считаем в этом же проходе).
        Double rasterMinX = null;
        Double rasterMaxX = null;
        Double rasterMinY = null;
        Double rasterMaxY = null;
        for (RasterImage raster : rasters) {
            if (raster.vertices == null || raster.vertices.isEmpty()) {
                continue;
            }
            double minX = Double.POSITIVE_INFINITY;
            double maxX = Double.NEGATIVE_INFINITY;
            double minY = Double.POSITIVE_INFINITY;
            double maxY = Double.NEGATIVE_INFINITY;
            for (Vertex v : raster.vertices) {
                if (!Double.isFinite(v.x()) || !Double.isFinite(v.y())) {
                    continue;
                }
                minX = Math.min(minX, v.x());
                maxX = Math.max(maxX, v.x());
                minY = Math.min(minY, v.y());
                maxY = Math.max(maxY, v.y());
            }
            if (minX == Double.POSITIVE_INFINITY) {
                continue;
            }
            rasterMinX = min(rasterMinX, minX);
            rasterMaxX = max(rasterMaxX, maxX);
            rasterMinY = min(rasterMinY, minY);
            rasterMaxY = max(rasterMaxY, maxY);
        }

        List<TileDensityDto> topTiles = density.entrySet().stream()
                .sorted(Comparator
                        .comparingLong((Map.Entry<TileKey, long[]> e) ->
                                e.getValue()[0] + e.getValue()[1])
                        .reversed())
                .limit(limit)
                .map(e -> toTileDensity(e.getKey(), e.getValue(), tileDataBounds.get(e.getKey())))
                .toList();

        BoundsDto bounds = mergeBounds(
                pointBounds, polyMinX, polyMinY, polyMaxX, polyMaxY,
                annotationBounds, rasterMinX, rasterMinY, rasterMaxX, rasterMaxY);

        return new OverviewDto(
                bounds, topTiles, totalPoints, polylines.size(), TILE_SIZE);
    }

    private TileDensityDto toTileDensity(TileKey key, long[] counts, double[] dataBounds) {
        long points = counts[0];
        long polylines = counts[1];
        BoundsDto bounds = dataBounds != null
                ? new BoundsDto(dataBounds[0], dataBounds[2], dataBounds[1], dataBounds[3])
                : tileBounds(key.x(), key.y());
        return new TileDensityDto(
                key.x(), key.y(), points, polylines, points + polylines, bounds);
    }

    private BoundsDto tileBounds(int tileX, int tileY) {
        double minX = tileX * (double) TILE_SIZE;
        double minY = tileY * (double) TILE_SIZE;
        return new BoundsDto(minX, minY, minX + TILE_SIZE, minY + TILE_SIZE);
    }

    private BoundsDto mergeBounds(Object[] pointBounds,
                                  Double polyMinX, Double polyMinY,
                                  Double polyMaxX, Double polyMaxY,
                                  Object[] annotationBounds,
                                  Double rasterMinX, Double rasterMinY,
                                  Double rasterMaxX, Double rasterMaxY) {
        Double minX = null;
        Double maxX = null;
        Double minY = null;
        Double maxY = null;
        if (pointBounds != null && pointBounds.length == 4 && pointBounds[0] != null) {
            minX = ((Number) pointBounds[0]).doubleValue();
            maxX = ((Number) pointBounds[1]).doubleValue();
            minY = ((Number) pointBounds[2]).doubleValue();
            maxY = ((Number) pointBounds[3]).doubleValue();
        }
        if (annotationBounds != null && annotationBounds.length == 4 && annotationBounds[0] != null) {
            minX = min(minX, ((Number) annotationBounds[0]).doubleValue());
            maxX = max(maxX, ((Number) annotationBounds[1]).doubleValue());
            minY = min(minY, ((Number) annotationBounds[2]).doubleValue());
            maxY = max(maxY, ((Number) annotationBounds[3]).doubleValue());
        }
        minX = min(minX, polyMinX);
        maxX = max(maxX, polyMaxX);
        minY = min(minY, polyMinY);
        maxY = max(maxY, polyMaxY);
        minX = min(minX, rasterMinX);
        maxX = max(maxX, rasterMaxX);
        minY = min(minY, rasterMinY);
        maxY = max(maxY, rasterMaxY);
        if (minX == null) {
            return null;
        }
        return new BoundsDto(minX, minY, maxX, maxY);
    }

    /** Номер тайла по координате (совпадает с формулой из миграции V3). */
    private static int tile(double coordinate) {
        return (int) Math.floor(coordinate / TILE_SIZE);
    }

    private static Double min(Double a, Double b) {
        if (a == null) {
            return b;
        }
        if (b == null) {
            return a;
        }
        return Math.min(a, b);
    }

    private static Double max(Double a, Double b) {
        if (a == null) {
            return b;
        }
        if (b == null) {
            return a;
        }
        return Math.max(a, b);
    }

    /** Ключ тайла (X, Y). */
    private record TileKey(int x, int y) {
    }
}
