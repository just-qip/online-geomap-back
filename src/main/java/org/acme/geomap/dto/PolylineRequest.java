package org.acme.geomap.dto;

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
}