package org.acme.geomap.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * DTO входящего запроса на создание/обновление точки.
 *
 * <p>Валидация выполняется Hibernate Validator при {@code @Valid} в ресурсе.
 *
 * @param number      номер точки
 * @param name        название
 * @param description описание
 * @param x           геодезическая X (восток)
 * @param y           геодезическая Y (север, растёт вверх)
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
        Double y
) {
}