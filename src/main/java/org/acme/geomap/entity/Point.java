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
 * Точка геодезической карты.
 *
 * <p>Координаты хранятся в геодезической системе (ось Y растёт вверх).
 * Переворот оси Y выполняется только на фронтенде при рендере.
 *
 * <p>Валидация входных данных вынесена в {@code PointRequest} (DTO),
 * сущность остаётся «чистой» — только маппинг на таблицу {@code geomap.point}.
 */
@Entity
@Table(name = "point", schema = "geomap")
public class Point extends PanacheEntityBase {

    /** Первичный ключ. До persist() равен {@code null}. */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    /** Номер точки (например, "1", "2", "A-105"). Обязателен, уникальность не гарантируется. */
    @Column(name = "point_number", length = 64, nullable = false)
    public String number;

    /** Название точки. */
    @Column(length = 255)
    public String name;

    /** Описание / примечание. */
    @Column(length = 2000)
    public String description;

    /** Геодезическая X (восток). */
    @Column(nullable = false)
    public Double x;

    /** Геодезическая Y (север) — растёт вверх. */
    @Column(nullable = false)
    public Double y;

    /**
     * Номер тайла по X. Вычисляется БД (generated column), размер тайла — 1000 единиц.
     * Поле только для чтения.
     */
    @Column(name = "tile_x", insertable = false, updatable = false)
    public Integer tileX;

    /**
     * Номер тайла по Y. Вычисляется БД (generated column), размер тайла — 1000 единиц.
     * Поле только для чтения.
     */
    @Column(name = "tile_y", insertable = false, updatable = false)
    public Integer tileY;

    /** Момент создания записи. Проставляется Hibernate при flush транзакции. */
    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    public OffsetDateTime createdAt;

    /** Момент последнего изменения. Проставляется Hibernate при flush транзакции. */
    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    public OffsetDateTime updatedAt;
}