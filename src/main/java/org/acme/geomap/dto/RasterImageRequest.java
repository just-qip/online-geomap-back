package org.acme.geomap.dto;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;

import org.acme.geomap.entity.Vertex;

/**
 * Запрос на создание растровой подложки (формируется при импорте DXF).
 *
 * @param name     название подложки
 * @param path     путь к файлу изображения (из IMAGEDEF)
 * @param layer    слой DXF
 * @param vertices углы рамки подложки
 */
public record RasterImageRequest(
        @NotBlank String name,
        String path,
        String layer,
        @NotEmpty List<Vertex> vertices
) {

    /** Защитная копия списка вершин (устраняет EI_EXPOSE_REP2). */
    public RasterImageRequest {
        vertices = vertices == null
                ? List.of()
                : List.copyOf(new ArrayList<>(vertices));
    }

    /** Возвращаем неизменяемое представление (устраняет EI_EXPOSE_REP). */
    @Override
    public List<Vertex> vertices() {
        return Collections.unmodifiableList(vertices);
    }
}
