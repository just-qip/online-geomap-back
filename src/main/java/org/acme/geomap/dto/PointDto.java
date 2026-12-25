package org.acme.geomap.dto;

import java.time.OffsetDateTime;

import org.acme.geomap.entity.Point;

/**
 * DTO для отдачи точки фронтенду.
 */
public record PointDto(
        Long id,
        String number,
        String name,
        String description,
        Double x,
        Double y,
        Double z,
        Integer tileX,
        Integer tileY,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {

    /** Маппинг сущности в DTO. */
    public static PointDto from(Point p) {
        return new PointDto(
                p.id,
                p.number,
                p.name,
                p.description,
                p.x,
                p.y,
                p.z,
                p.tileX,
                p.tileY,
                p.createdAt,
                p.updatedAt
        );
    }
}