package org.acme.geomap.dto;

import org.acme.geomap.entity.Annotation;

/**
 * DTO для отдачи текстовой надписи фронтенду.
 */
public record AnnotationDto(
        Long id,
        String content,
        Double x,
        Double y,
        Double z,
        Double height,
        Double rotation,
        String layer,
        String color
) {

    /** Маппинг сущности в DTO. */
    public static AnnotationDto from(Annotation a) {
        return new AnnotationDto(
                a.id,
                a.content,
                a.x,
                a.y,
                a.z,
                a.height,
                a.rotation,
                a.layer,
                a.color
        );
    }
}
