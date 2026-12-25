package org.acme.geomap.dto;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collections;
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

    /**
     * Защитная копия списка вершин при создании DTO.
     * Устраняет EI_EXPOSE_REP2.
     */
    public PolylineDto {
        vertices = vertices == null
                ? List.of()
                : List.copyOf(new ArrayList<>(vertices));
    }

    /**
     * Возвращаем неизменяемое представление.
     * Устраняет EI_EXPOSE_REP.
     */
    @Override
    public List<Vertex> vertices() {
        return Collections.unmodifiableList(vertices);
    }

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