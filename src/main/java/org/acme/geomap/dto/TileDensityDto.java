package org.acme.geomap.dto;

/**
 * Плотность объектов (точек и линий) в одном тайле.
 *
 * @param tileX         номер тайла по X
 * @param tileY         номер тайла по Y
 * @param pointCount    количество точек в тайле
 * @param polylineCount количество линий, пересекающих тайл
 * @param totalCount    суммарное количество объектов в тайле
 * @param bounds        геодезические границы данных внутри тайла (а не всего тайла)
 */
public record TileDensityDto(
        int tileX,
        int tileY,
        long pointCount,
        long polylineCount,
        long totalCount,
        BoundsDto bounds
) {
}
