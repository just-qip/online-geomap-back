package org.acme.geomap.dto;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.acme.geomap.entity.RasterImage;
import org.acme.geomap.entity.Vertex;

/**
 * DTO для отдачи растровой подложки фронтенду.
 */
public record RasterImageDto(
        Long id,
        String name,
        String path,
        String layer,
        List<Vertex> vertices,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {

    /** Защитная копия списка вершин (устраняет EI_EXPOSE_REP2). */
    public RasterImageDto {
        vertices = vertices == null
                ? List.of()
                : List.copyOf(new ArrayList<>(vertices));
    }

    /** Возвращаем неизменяемое представление (устраняет EI_EXPOSE_REP). */
    @Override
    public List<Vertex> vertices() {
        return Collections.unmodifiableList(vertices);
    }

    /** Маппинг сущности в DTO. */
    public static RasterImageDto from(RasterImage r) {
        return new RasterImageDto(
                r.id,
                r.name,
                r.path,
                r.layer,
                r.vertices,
                r.createdAt,
                r.updatedAt
        );
    }
}
