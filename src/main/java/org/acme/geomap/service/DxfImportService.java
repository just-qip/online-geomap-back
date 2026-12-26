package org.acme.geomap.service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.acme.geomap.cache.PointCacheLayer;
import org.acme.geomap.cache.PolylineCacheLayer;
import org.acme.geomap.dto.DxfImportResultDto;
import org.acme.geomap.dto.PointRequest;
import org.acme.geomap.dto.PolylineRequest;
import org.acme.geomap.entity.LineStyle;
import org.acme.geomap.entity.Point;
import org.acme.geomap.entity.Polyline;
import org.acme.geomap.entity.Vertex;
import org.jboss.logging.Logger;
import org.jboss.resteasy.reactive.multipart.FileUpload;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.LinearRing;
import org.locationtech.jts.geom.Polygon;

import com.nanodxf.CADParser;
import com.nanodxf.ParseResult;
import com.nanodxf.entity.CADEntity;

import io.smallrye.mutiny.Uni;
import io.vertx.core.Vertx;

/**
 * Сервис импорта DXF-файлов.
 *
 * <p>Парсинг (тяжёлая CPU/IO-операция) выполняется на worker-пуле Vert.x
 * через {@link Vertx#executeBlocking(Callable)} — по завершении результат
 * возвращается на EventLoop. Это критично для Hibernate Reactive, который
 * требует EventLoop-поток для {@code Panache.withSession/withTransaction}.
 */
@ApplicationScoped
public class DxfImportService {

    private static final Logger LOG = Logger.getLogger(DxfImportService.class);

    /** Кэш-слой точек. */
    @Inject
    PointCacheLayer pointCache;

    /** Кэш-слой линий. */
    @Inject
    PolylineCacheLayer polylineCache;

    /** Vert.x — для выполнения блокирующего парсинга на worker-пуле. */
    @Inject
    Vertx vertx;

    /**
     * Импортирует DXF-файл.
     *
     * @param file    загруженный файл
     * @param invertY инвертировать ли ось Y (y → -y)
     * @return результат импорта (количество точек/линий и предупреждения)
     */
    public Uni<DxfImportResultDto> importDxf(FileUpload file, boolean invertY) {
        // Парсим на worker-пуле Vert.x; результат приходит обратно на EventLoop,
        // откуда уже безопасно вызывать Hibernate Reactive (save).
        return executeBlocking(() -> parse(file.filePath(), invertY))
                .flatMap(this::save);
    }

    /**
     * Запускает блокирующую задачу на worker-пуле Vert.x и возвращает
     * результат обратно на EventLoop, на котором был вызван метод.
     */
    private <T> Uni<T> executeBlocking(Callable<T> task) {
        return Uni.createFrom().emitter(em -> vertx.executeBlocking(task)
                .onComplete(ar -> {
                    if (ar.succeeded()) {
                        em.complete(ar.result());
                    } else {
                        em.fail(ar.cause());
                    }
                }));
    }

    private Uni<DxfImportResultDto> save(ParseOutcome outcome) {
        if (outcome.points().isEmpty() && outcome.polylines().isEmpty()) {
            return Uni.createFrom().item(new DxfImportResultDto(
                    0, 0, outcome.warnings()));
        }

        Uni<List<Point>> pointsUni = outcome.points().isEmpty()
                ? Uni.createFrom().item(List.of())
                : pointCache.createBatch(outcome.points());

        Uni<List<Polyline>> polylinesUni = outcome.polylines().isEmpty()
                ? Uni.createFrom().item(List.of())
                : polylineCache.createBatch(outcome.polylines());

        return pointsUni.flatMap(points -> polylinesUni
                .map(polylines -> new DxfImportResultDto(
                        points.size(),
                        polylines.size(),
                        outcome.warnings())));
    }

    private ParseOutcome parse(Path path, boolean invertY) {
        List<String> warnings = new ArrayList<>();
        if (invertY) {
            warnings.add("Применена инверсия оси Y (y → -y)");
        }

        List<PointRequest> pointRequests = new ArrayList<>();
        List<PolylineRequest> polylineRequests = new ArrayList<>();

        try {
            byte[] bytes = Files.readAllBytes(path);
            Path parsePath = path;
            Path tempAscii = null;

            if (BinaryDxfConverter.isBinaryDxf(bytes)) {
                tempAscii = Files.createTempFile("dxf-ascii-", ".dxf");
                Files.write(tempAscii, BinaryDxfConverter.toAscii(bytes));
                parsePath = tempAscii;
                warnings.add("Бинарный DXF преобразован в текстовый для импорта");
            }

            try {
                ParseResult result = new CADParser().parse(parsePath);
                for (CADEntity entity : result.getEntities()) {
                    String type = entity.getType();
                    if ("POINT".equals(type)) {
                        convertPoint(entity, pointRequests, warnings, invertY);
                    } else if ("LINE".equals(type)) {
                        convertLine(entity, polylineRequests, warnings, invertY);
                    } else if ("LWPOLYLINE".equals(type)) {
                        convertLwPolyline(entity, polylineRequests, warnings, invertY);
                    }
                    // Остальные типы (ARC, CIRCLE, TEXT и т.д.) пока игнорируем.
                }
            } finally {
                if (tempAscii != null) {
                    Files.deleteIfExists(tempAscii);
                }
            }
        } catch (Exception e) {
            LOG.error("Ошибка парсинга DXF", e);
            warnings.add("Ошибка парсинга DXF: " + e.getMessage());
        }

        return new ParseOutcome(pointRequests, polylineRequests, warnings);
    }

    // ---------- POINT ----------

    private void convertPoint(CADEntity entity,
                              List<PointRequest> out,
                              List<String> warnings,
                              boolean invertY) {
        Geometry geom = entity.geometry();
        if (geom == null || geom.isEmpty()) {
            warnings.add("POINT без геометрии, пропущен");
            return;
        }
        Coordinate coord = geom.getCoordinate();
        double x = coord.x;
        double y = applyY(coord.y, invertY);
        double z = coord.z;

        Object elevation = entity.getProperties().get("elevation");
        if (elevation instanceof Number n) {
            z = n.doubleValue();
        }

        String number = entity.getHandle() != null
                ? entity.getHandle()
                : UUID.randomUUID().toString();

        out.add(new PointRequest(
                number,
                entity.getLayer() != null ? entity.getLayer() : "",
                "",
                x,
                y,
                z
        ));
    }

    // ---------- LINE ----------

    private void convertLine(CADEntity entity,
                             List<PolylineRequest> out,
                             List<String> warnings,
                             boolean invertY) {
        Geometry geom = entity.geometry();
        if (geom == null || geom.getNumPoints() < 2) {
            warnings.add("LINE с менее чем 2 вершинами, пропущена");
            return;
        }
        List<Vertex> vertices = toVertices(geom.getCoordinates(), invertY);
        LineStyle style = buildStyle(entity);
        out.add(new PolylineRequest(
                "LINE-" + safeName(entity),
                entity.getLayer() != null ? entity.getLayer() : "",
                false,
                vertices,
                style
        ));
    }

    // ---------- LWPOLYLINE ----------

    private void convertLwPolyline(CADEntity entity,
                                   List<PolylineRequest> out,
                                   List<String> warnings,
                                   boolean invertY) {
        Geometry geom = entity.geometry();
        if (geom == null || geom.isEmpty()) {
            warnings.add("LWPOLYLINE без геометрии, пропущена");
            return;
        }

        if (geom instanceof Polygon polygon) {
            if (polygon.getNumInteriorRing() > 0) {
                warnings.add("LWPOLYLINE с отверстиями: импортируется только внешний контур");
            }
            List<Vertex> vertices = toVertices(
                    polygon.getExteriorRing().getCoordinates(), invertY);
            LineStyle style = buildStyle(entity);
            out.add(new PolylineRequest(
                    "LWPOLYLINE-" + safeName(entity),
                    entity.getLayer() != null ? entity.getLayer() : "",
                    true,
                    vertices,
                    style
            ));
        } else if (geom instanceof LinearRing ring) {
            List<Vertex> vertices = toVertices(ring.getCoordinates(), invertY);
            LineStyle style = buildStyle(entity);
            out.add(new PolylineRequest(
                    "LWPOLYLINE-" + safeName(entity),
                    entity.getLayer() != null ? entity.getLayer() : "",
                    true,
                    vertices,
                    style
            ));
        } else {
            List<Vertex> vertices = toVertices(geom.getCoordinates(), invertY);
            LineStyle style = buildStyle(entity);
            out.add(new PolylineRequest(
                    "LWPOLYLINE-" + safeName(entity),
                    entity.getLayer() != null ? entity.getLayer() : "",
                    false,
                    vertices,
                    style
            ));
        }
    }

    // ---------- Стиль ----------

    private LineStyle buildStyle(CADEntity entity) {
        String trueColor = null;
        Object rgb = entity.getProperties().get("colorRgb");
        if (rgb instanceof int[] arr && arr.length >= 3) {
            trueColor = String.format("#%02X%02X%02X", arr[0], arr[1], arr[2]);
        }

        Integer aciColor = null;
        Object aci = entity.getProperties().get("colorAci");
        if (aci instanceof Number n) {
            aciColor = n.intValue();
        }

        Integer lineweight = null;
        Object lw = entity.getProperties().get("lineWeight");
        if (lw instanceof Number n) {
            lineweight = n.intValue();
        }

        String linetype = null;
        Object lt = entity.getProperties().get("lineType");
        if (lt instanceof String s && !s.isBlank()) {
            linetype = s;
        }

        Double scale = null;
        Object sc = entity.getProperties().get("linetypeScale");
        if (sc instanceof Number n) {
            scale = n.doubleValue();
        }

        return new LineStyle(linetype, aciColor, trueColor, lineweight, scale);
    }

    // ---------- helpers ----------

    /**
     * Применяет инверсию к координате Y при необходимости.
     */
    private double applyY(double y, boolean invertY) {
        return invertY ? -y : y;
    }

    private List<Vertex> toVertices(Coordinate[] coords, boolean invertY) {
        List<Vertex> vertices = new ArrayList<>(coords.length);
        for (Coordinate c : coords) {
            vertices.add(new Vertex(c.x, applyY(c.y, invertY), c.z));
        }
        return vertices;
    }

    private String safeName(CADEntity entity) {
        if (entity.getHandle() != null) {
            return entity.getHandle();
        }
        return UUID.randomUUID().toString();
    }

    /** Результат парсинга до сохранения в БД. */
    private record ParseOutcome(
            List<PointRequest> points,
            List<PolylineRequest> polylines,
            List<String> warnings
    ) {
        ParseOutcome {
            points = List.copyOf(points);
            polylines = List.copyOf(polylines);
            warnings = List.copyOf(warnings);
        }
    }
}