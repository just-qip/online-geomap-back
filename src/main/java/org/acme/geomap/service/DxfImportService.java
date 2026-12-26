package org.acme.geomap.service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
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
import org.locationtech.jts.geom.GeometryCollection;
import org.locationtech.jts.geom.LineString;
import org.locationtech.jts.geom.LinearRing;
import org.locationtech.jts.geom.Polygon;

import com.nanodxf.CADParser;
import com.nanodxf.ParseConfig;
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

    /**
     * Типы сущностей-аннотаций, которые не являются геометрией карты
     * (текст, размеры, выноски и т.п.) и потому пропускаются при импорте.
     */
    private static final Set<String> NON_GEOMETRY_TYPES = Set.of(
            "TEXT", "MTEXT", "ATTDEF", "ATTRIB", "DIMENSION", "LEADER",
            "MULTILEADER", "TOLERANCE", "VIEWPORT", "IMAGE");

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
     * @param file                загруженный файл
     * @param invertY             инвертировать ли ось Y (y → -y)
     * @param applyUnitConversion переводить ли координаты из единиц $INSUNITS в метры
     * @param coordOrder          порядок осей в DXF (XYZ по умолчанию; ZXY — если первой
     *                            в файле идёт высота)
     * @return результат импорта (количество точек/линий и предупреждения)
     */
    public Uni<DxfImportResultDto> importDxf(FileUpload file, boolean invertY,
                                             boolean applyUnitConversion,
                                             String coordOrder) {
        // Парсим на worker-пуле Vert.x; результат приходит обратно на EventLoop,
        // откуда уже безопасно вызывать Hibernate Reactive (save).
        return executeBlocking(
                () -> parse(file.filePath(), invertY, applyUnitConversion, coordOrder))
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

    private ParseOutcome parse(Path path, boolean invertY, boolean applyUnitConversion,
                               String coordOrder) {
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
                ParseConfig config = ParseConfig.builder()
                        .applyUnitConversion(applyUnitConversion)
                        .build();
                ParseResult result = new CADParser(config).parse(parsePath);
                if (result.getMetadata() != null) {
                    int insUnits = result.getMetadata().getInsunits();
                    warnings.add("Единицы чертежа: " + unitName(insUnits)
                            + " (INSUNITS=" + insUnits + ", конвертация в метры "
                            + (applyUnitConversion ? "включена" : "выключена") + ")");
                }
                for (CADEntity entity : result.getEntities()) {
                    convertEntity(entity, pointRequests, polylineRequests, warnings,
                            invertY, coordOrder);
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

    // ---------- Сущности ----------

    /**
     * Преобразует одну сущность DXF в точку/полилинии карты.
     *
     * <p>{@code POINT} импортируется как точка; текстовые/размерные аннотации
     * пропускаются; все остальные типы (LINE, LWPOLYLINE, POLYLINE, CIRCLE,
     * ARC, ELLIPSE, SPLINE, SOLID, 3DFACE, HATCH, MLINE, INSERT и т.д.)
     * преобразуются через их JTS-геометрию.
     */
    private void convertEntity(CADEntity entity,
                               List<PointRequest> points,
                               List<PolylineRequest> polylines,
                               List<String> warnings,
                               boolean invertY,
                               String coordOrder) {
        String type = entity.getType();
        if ("POINT".equals(type)) {
            convertPoint(entity, points, warnings, invertY, coordOrder);
            return;
        }
        if (NON_GEOMETRY_TYPES.contains(type)) {
            return;
        }
        convertGeometry(entity, entity.geometry(), points, polylines, warnings,
                invertY, coordOrder);
    }

    /** Преобразует JTS-геометрию сущности в точки и/или полилинии. */
    private void convertGeometry(CADEntity entity,
                                 Geometry geom,
                                 List<PointRequest> points,
                                 List<PolylineRequest> polylines,
                                 List<String> warnings,
                                 boolean invertY,
                                 String coordOrder) {
        if (geom == null || geom.isEmpty()) {
            return;
        }
        if (geom instanceof GeometryCollection collection) {
            for (int i = 0; i < collection.getNumGeometries(); i++) {
                convertGeometry(entity, collection.getGeometryN(i),
                        points, polylines, warnings, invertY, coordOrder);
            }
            return;
        }
        if (geom instanceof org.locationtech.jts.geom.Point jtsPoint) {
            Coordinate c = jtsPoint.getCoordinate();
            double[] xyz = ordered(c.x, c.y, c.z, coordOrder);
            if (!isFinite(xyz)) {
                warnings.add(entity.getType()
                        + " с недопустимыми координатами (NaN/Infinity), пропущена");
                return;
            }
            points.add(buildPoint(entity, xyz[0], applyY(xyz[1], invertY), xyz[2]));
            return;
        }
        if (geom instanceof Polygon polygon) {
            if (polygon.getNumInteriorRing() > 0) {
                warnings.add(entity.getType()
                        + " с отверстиями: импортируется только внешний контур");
            }
            addPolyline(entity, polygon.getExteriorRing().getCoordinates(),
                    true, polylines, warnings, invertY, coordOrder);
            return;
        }
        if (geom instanceof LineString line) {
            boolean closed = line instanceof LinearRing || line.isClosed();
            addPolyline(entity, line.getCoordinates(), closed, polylines, warnings,
                    invertY, coordOrder);
        }
    }

    private void addPolyline(CADEntity entity, Coordinate[] coords, boolean closed,
                             List<PolylineRequest> polylines,
                             List<String> warnings,
                             boolean invertY,
                             String coordOrder) {
        if (coords == null || coords.length < 2) {
            warnings.add(entity.getType() + " с менее чем 2 вершинами, пропущена");
            return;
        }
        List<Vertex> vertices = toVertices(coords, invertY, coordOrder);
        if (vertices.size() < 2) {
            warnings.add(entity.getType()
                    + " с менее чем 2 допустимыми вершинами (NaN/Infinity), пропущена");
            return;
        }
        polylines.add(new PolylineRequest(
                entity.getType() + "-" + safeName(entity),
                layer(entity),
                closed,
                vertices,
                buildStyle(entity)));
    }

    private PointRequest buildPoint(CADEntity entity, double x, double y, double z) {
        String number = entity.getHandle() != null
                ? entity.getHandle()
                : UUID.randomUUID().toString();
        return new PointRequest(number, layer(entity), "", x, y, z);
    }

    private String layer(CADEntity entity) {
        return entity.getLayer() != null ? entity.getLayer() : "";
    }

    /** Читаемое название единиц $INSUNITS для предупреждений. */
    private String unitName(int insUnits) {
        return switch (insUnits) {
            case 0 -> "без единиц (unitless)";
            case 1 -> "дюймы";
            case 2 -> "футы";
            case 4 -> "миллиметры";
            case 5 -> "сантиметры";
            case 6 -> "метры";
            case 7 -> "километры";
            default -> "код " + insUnits;
        };
    }

    // ---------- POINT ----------

    private void convertPoint(CADEntity entity,
                              List<PointRequest> out,
                              List<String> warnings,
                              boolean invertY,
                              String coordOrder) {
        Geometry geom = entity.geometry();
        if (geom == null || geom.isEmpty()) {
            warnings.add("POINT без геометрии, пропущен");
            return;
        }
        Coordinate coord = geom.getCoordinate();
        double z = coord.z;
        Object elevation = entity.getProperties().get("elevation");
        if (elevation instanceof Number n) {
            z = n.doubleValue();
        }
        double[] xyz = ordered(coord.x, coord.y, z, coordOrder);
        if (!isFinite(xyz)) {
            warnings.add("POINT с недопустимыми координатами (NaN/Infinity), пропущен");
            return;
        }
        out.add(buildPoint(entity, xyz[0], applyY(xyz[1], invertY), xyz[2]));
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

    private List<Vertex> toVertices(Coordinate[] coords, boolean invertY, String coordOrder) {
        List<Vertex> vertices = new ArrayList<>(coords.length);
        for (Coordinate c : coords) {
            double[] xyz = ordered(c.x, c.y, c.z, coordOrder);
            if (!isFinite(xyz)) {
                continue;
            }
            vertices.add(new Vertex(xyz[0], applyY(xyz[1], invertY), xyz[2]));
        }
        return vertices;
    }

    /** Все ли значения конечны (не NaN и не ±Infinity). */
    private boolean isFinite(double[] values) {
        for (double v : values) {
            if (!Double.isFinite(v)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Переставляет оси координат согласно порядку в DXF-файле.
     *
     * <p>nano-dxf всегда читает group code 10 как x, 20 как y, 30 как z.
     * Некоторые геодезические САПР пишут координаты в ином порядке, например
     * {@code ZXY} (первой идёт высота). Параметр {@code order} описывает,
     * чему соответствуют group code 10/20/30; результат — фактические (X, Y, Z).
     */
    private double[] ordered(double x, double y, double z, String order) {
        return switch (order == null ? "XYZ" : order.toUpperCase()) {
            case "ZXY" -> new double[]{y, z, x};
            case "YXZ" -> new double[]{y, x, z};
            case "XZY" -> new double[]{x, z, y};
            case "YZX" -> new double[]{z, x, y};
            case "ZYX" -> new double[]{z, y, x};
            default -> new double[]{x, y, z};
        };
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