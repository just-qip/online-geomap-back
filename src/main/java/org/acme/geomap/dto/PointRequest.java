package org.acme.geomap.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * DTO входящего запроса на создание/обновление точки.
 */
public record PointRequest(
        @NotBlank
        @Size(max = 64)
        String number,

        @Size(max = 255)
        String name,

        @Size(max = 2000)
        String description,

        @NotNull
        Double x,

        @NotNull
        Double y,

        @NotNull
        Double z
) {
}