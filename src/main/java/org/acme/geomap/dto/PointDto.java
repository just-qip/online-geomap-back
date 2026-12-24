package org.acme.geomap.dto;

import java.time.OffsetDateTime;

import org.acme.geomap.entity.Point;

/**
 * DTO для отдачи точки фронтенду.
 *
 * <p>Содержит все поля сущности, включая вычисленные координаты тайла.
 *
 * @param id          первичный ключ
 * @param number      номер точки
 * @param name        название
 * @param description описание
 * @param x           геодезическая X (восток)
 * @param y           геодезическая Y (север, растёт вверх)
 * @param tileX       номер тайла по X (вычисляется БД)
 * @param tileY       номер тайла по Y (вычисляется БД)
 * @param createdAt   момент создания
 * @param updatedAt   момент последнего изменения
 */
public record PointDto(
        Long id,
        String number,
        String name,
        String description,
        Double x,
        Double y,
        Integer tileX,
        Integer tileY,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {

    /**
     * Маппинг сущности в DTO.
     *
     * @param p сущность точки
     * @return DTO; никогда не {@code null}, если {@code p != null}
     */
    public static PointDto from(Point p) {
        return new PointDto(
                p.id,
                p.number,
                p.name,
                p.description,
                p.x,
                p.y,
                p.tileX,
                p.tileY,
                p.createdAt,
                p.updatedAt
        );
    }
}