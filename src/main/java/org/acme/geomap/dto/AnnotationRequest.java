package org.acme.geomap.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * Запрос на создание текстовой надписи (формируется при импорте DXF).
 *
 * @param content  текст надписи
 * @param x        геодезическая X (восток)
 * @param y        геодезическая Y (север, растёт вверх)
 * @param z        геодезическая Z (высота)
 * @param height   высота текста в единицах чертежа
 * @param rotation угол поворота (градусы, против часовой стрелки)
 * @param layer    слой DXF
 * @param color    цвет #RRGGBB
 */
public record AnnotationRequest(
        @NotBlank String content,
        @NotNull Double x,
        @NotNull Double y,
        @NotNull Double z,
        Double height,
        Double rotation,
        String layer,
        String color
) {
}
