package org.acme.geomap.dto;

import java.time.OffsetDateTime;
import java.util.List;

import org.acme.geomap.entity.Polyline;
import org.acme.geomap.entity.Vertex;

/**
 * DTO для отдачи линии фронтенду.
 */
public record PolylineDto(
        Long id,
        String name,
        String description,
        Boolean closed,
        List<Vertex> vertices,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {

    /** Маппинг сущности в DTO. */
    public static PolylineDto from(Polyline p) {
        return new PolylineDto(
                p.id,
                p.name,
                p.description,
                p.closed,
                p.vertices,
                p.createdAt,
                p.updatedAt
        );
    }
}