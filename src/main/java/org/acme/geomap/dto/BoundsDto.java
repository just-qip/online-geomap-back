package org.acme.geomap.dto;

/**
 * Геодезические границы (bounding box) набора данных.
 *
 * @param minX минимальная X (восток)
 * @param minY минимальная Y (север)
 * @param maxX максимальная X (восток)
 * @param maxY максимальная Y (север)
 */
public record BoundsDto(
        double minX,
        double minY,
        double maxX,
        double maxY
) {
}
