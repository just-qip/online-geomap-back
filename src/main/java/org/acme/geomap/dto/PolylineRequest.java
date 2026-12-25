package org.acme.geomap.dto;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import org.acme.geomap.entity.Vertex;

/**
 * DTO входящего запроса на создание/обновление линии.
 */
public record PolylineRequest(
        @NotBlank
        @Size(max = 255)
        String name,

        @Size(max = 2000)
        String description,

        Boolean closed,

        @NotEmpty
        List<Vertex> vertices
) {

        /**
         * Компактный конструктор: делаем защитную копию списка вершин,
         * чтобы внешний код не мог изменить внутреннее состояние DTO.
         * Это устраняет предупреждение SpotBugs EI_EXPOSE_REP2.
         */
        public PolylineRequest {
                vertices = vertices == null
                        ? List.of()
                        : List.copyOf(new ArrayList<>(vertices));
        }

        /**
         * Переопределяем геттер, чтобы возвращать неизменяемое представление.
         * Устраняет EI_EXPOSE_REP.
         */
        @Override
        public List<Vertex> vertices() {
                return Collections.unmodifiableList(vertices);
        }
}