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
 * Растровая подложка (IMAGE), импортированная из DXF.
 *
 * <p>Хранит геопривязку (рамку из углов) и путь к файлу изображения. Пиксели
 * самого растра в DXF не встроены — там только ссылка на внешний файл.
 */
@Entity
@Table(name = "raster_image", schema = "geomap")
public class RasterImage extends PanacheEntityBase {

    /** Первичный ключ. До persist() равен {@code null}. */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    /** Название подложки (IMAGE-handle). */
    @Column(nullable = false, length = 255)
    public String name;

    /** Путь к файлу изображения (из IMAGEDEF). */
    @Column(length = 2000)
    public String path;

    /** Слой DXF. */
    @Column(length = 255)
    public String layer;

    /**
     * Углы рамки подложки в геодезических координатах (замкнутый контур).
     * Сериализуется в JSONB-колонку.
     */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb", nullable = false)
    public List<Vertex> vertices;

    /** Момент создания записи. */
    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    public OffsetDateTime createdAt;

    /** Момент последнего изменения. */
    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    public OffsetDateTime updatedAt;
}
