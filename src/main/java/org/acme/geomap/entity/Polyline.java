package org.acme.geomap.entity;

import java.time.OffsetDateTime;
import java.util.List;

import io.quarkus.hibernate.reactive.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

/**
 * Линия (полилиния) — последовательность вершин в геодезических координатах.
 *
 * <p>Вершины и стиль хранятся в JSONB-колонках.
 */
@Entity
@Table(name = "polyline", schema = "geomap")
public class Polyline extends PanacheEntityBase {

    /** Первичный ключ. До persist() равен {@code null}. */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    /** Название линии. */
    @Column(nullable = false, length = 255)
    public String name;

    /** Описание. */
    @Column(length = 2000)
    public String description;

    /** Признак замкнутой линии. */
    @Column(nullable = false)
    public Boolean closed = false;

    /**
     * Вершины линии. Сериализуется в JSONB-колонку.
     * Формат: {@code [{"x":10.5,"y":20.1,"z":5.0}, ...]}.
     */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb", nullable = false)
    public List<Vertex> vertices;

    /**
     * Стиль линии (тип, цвет, толщина). Опционально; если {@code null} —
     * применяется дефолт при рендере (зелёная сплошная 0.25 мм).
     */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    public LineStyle style;

    /** Момент создания записи. */
    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    public OffsetDateTime createdAt;

    /** Момент последнего изменения. */
    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    public OffsetDateTime updatedAt;
}