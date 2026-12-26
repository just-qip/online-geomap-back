package org.acme.geomap.entity;

import java.time.OffsetDateTime;

import io.quarkus.hibernate.reactive.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

/**
 * Текстовая надпись (TEXT / MTEXT), импортированная из DXF.
 */
@Entity
@Table(name = "annotation", schema = "geomap")
public class Annotation extends PanacheEntityBase {

    /** Первичный ключ. До persist() равен {@code null}. */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    /** Текст надписи. */
    @Column(nullable = false, length = 4000)
    public String content;

    /** Геодезическая X (восток) — точка вставки. */
    @Column(nullable = false)
    public Double x;

    /** Геодезическая Y (север, растёт вверх) — точка вставки. */
    @Column(nullable = false)
    public Double y;

    /** Геодезическая Z (высота). */
    @Column(nullable = false)
    public Double z = 0.0;

    /** Высота текста в единицах чертежа. */
    @Column
    public Double height;

    /** Угол поворота (градусы, против часовой стрелки). */
    @Column
    public Double rotation;

    /** Слой DXF. */
    @Column(length = 255)
    public String layer;

    /** Цвет надписи #RRGGBB; {@code null} — по умолчанию. */
    @Column(length = 9)
    public String color;

    /** Момент создания записи. */
    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    public OffsetDateTime createdAt;

    /** Момент последнего изменения. */
    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    public OffsetDateTime updatedAt;
}
