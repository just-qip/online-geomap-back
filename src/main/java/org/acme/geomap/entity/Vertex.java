package org.acme.geomap.entity;

/**
 * Вершина линии в геодезических координатах.
 *
 * @param x геодезическая X (восток)
 * @param y геодезическая Y (север, растёт вверх)
 * @param z геодезическая Z (высота)
 */
public record Vertex(double x, double y, double z) {
}