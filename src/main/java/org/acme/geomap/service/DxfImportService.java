package org.acme.geomap.service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.acme.geomap.cache.AnnotationCacheLayer;
import org.acme.geomap.cache.PointCacheLayer;
import org.acme.geomap.cache.PolylineCacheLayer;
import org.acme.geomap.cache.RasterImageCacheLayer;
import org.acme.geomap.dto.AnnotationRequest;
import org.acme.geomap.dto.DxfImportResultDto;
import org.acme.geomap.dto.PointRequest;
import org.acme.geomap.dto.PolylineRequest;
import org.acme.geomap.dto.RasterImageRequest;
import org.acme.geomap.entity.Annotation;
import org.acme.geomap.entity.LineStyle;
import org.acme.geomap.entity.Point;
import org.acme.geomap.entity.Polyline;
import org.acme.geomap.entity.RasterImage;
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
import com.nanodxf.xdata.XDataEntry;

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
     * (размеры, выноски и т.п.) и потому пропускаются при импорте.
     * Текст (TEXT/MTEXT) и растровая подложка (IMAGE) импортируются отдельно.
     */
    private static final Set<String> NON_GEOMETRY_TYPES = Set.of(
            "ATTDEF", "ATTRIB", "DIMENSION", "LEADER",
            "MULTILEADER", "TOLERANCE", "VIEWPORT");

    /** XDATA-приложение, в котором OSM2CDR хранит атрибутику объектов карты. */
    private static final String OSM_APP = "OSM2CDR";

    /** Ключи XDATA OSM2CDR, которые переносятся в атрибуты импортируемого объекта. */
    private static final Set<String> OSM_KEYS =
            Set.of("NAME", "TYPE", "HOUSE", "STREET", "OSMID");

    /** Кэш-слой точек. */
    @Inject
    PointCacheLayer pointCache;

    /** Кэш-слой линий. */
    @Inject
    PolylineCacheLayer polylineCache;

    /** Кэш-слой текстовых надписей. */
    @Inject
    AnnotationCacheLayer annotationCache;

    /** Кэш-слой растровых подложек. */
    @Inject
    RasterImageCacheLayer rasterCache;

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
        if (outcome.points().isEmpty() && outcome.polylines().isEmpty()
                && outcome.annotations().isEmpty() && outcome.rasters().isEmpty()) {
            return Uni.createFrom().item(new DxfImportResultDto(
                    0, 0, 0, 0, outcome.warnings()));
        }

        Uni<List<Point>> pointsUni = outcome.points().isEmpty()
                ? Uni.createFrom().item(List.of())
                : pointCache.createBatch(outcome.points());

        Uni<List<Polyline>> polylinesUni = outcome.polylines().isEmpty()
                ? Uni.createFrom().item(List.of())
                : polylineCache.createBatch(outcome.polylines());

        Uni<List<Annotation>> annotationsUni = outcome.annotations().isEmpty()
                ? Uni.createFrom().item(List.of())
                : annotationCache.createBatch(outcome.annotations());

        Uni<List<RasterImage>> rastersUni = outcome.rasters().isEmpty()
                ? Uni.createFrom().item(List.of())
                : rasterCache.createBatch(outcome.rasters());

        return Uni.combine().all().unis(pointsUni, polylinesUni, annotationsUni, rastersUni)
                .asTuple()
                .map(tuple -> new DxfImportResultDto(
                        tuple.getItem1().size(),
                        tuple.getItem2().size(),
                        tuple.getItem3().size(),
                        tuple.getItem4().size(),
                        outcome.warnings()));
    }

    private ParseOutcome parse(Path path, boolean invertY, boolean applyUnitConversion,
                               String coordOrder) {
        List<String> warnings = new ArrayList<>();
        if (invertY) {
            warnings.add("Применена инверсия оси Y (y → -y)");
        }

        List<PointRequest> pointRequests = new ArrayList<>();
        List<PolylineRequest> polylineRequests = new ArrayList<>();
        List<AnnotationRequest> annotationRequests = new ArrayList<>();
        List<RasterImageRequest> rasterRequests = new ArrayList<>();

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
                    convertEntity(entity, pointRequests, polylineRequests,
                            annotationRequests, rasterRequests, warnings,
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

        return new ParseOutcome(pointRequests, polylineRequests, annotationRequests,
                rasterRequests, warnings);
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
                               List<AnnotationRequest> annotations,
                               List<RasterImageRequest> rasters,
                               List<String> warnings,
                               boolean invertY,
                               String coordOrder) {
        String type = entity.getType();
        if ("POINT".equals(type)) {
            convertPoint(entity, points, warnings, invertY, coordOrder);
            return;
        }
        if ("TEXT".equals(type) || "MTEXT".equals(type)) {
            convertAnnotation(entity, annotations, warnings, invertY, coordOrder);
            return;
        }
        if ("IMAGE".equals(type)) {
            convertRasterImage(entity, rasters, warnings, invertY, coordOrder);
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
        OsmAttributes osm = osmAttributes(entity);
        polylines.add(new PolylineRequest(
                polylineName(osm, entity),
                buildDescription(osm, entity),
                closed,
                vertices,
                buildStyle(entity)));
    }

    private PointRequest buildPoint(CADEntity entity, double x, double y, double z) {
        String number = entity.getHandle() != null
                ? entity.getHandle()
                : UUID.randomUUID().toString();
        OsmAttributes osm = osmAttributes(entity);
        String name = osm.name != null && !osm.name.isBlank()
                ? truncate(osm.name, 255)
                : layer(entity);
        return new PointRequest(number, name, buildDescription(osm, entity), x, y, z);
    }

    private String layer(CADEntity entity) {
        return entity.getLayer() != null ? entity.getLayer() : "";
    }

    // ---------- XDATA (OSM2CDR) ----------

    /**
     * Извлекает атрибутику объекта из XDATA приложения {@code OSM2CDR}.
     *
     * <p>В файлах OSM2CDR каждый объект несёт расширенные данные вида
     * {@code 1001 OSM2CDR 1000 TYPE 1000 landuse 1000 NAME 1000 ...}.
     * nano-dxf складывает их в {@code properties["xdata"]} как карту
     * «имя приложения → список {@link XDataEntry}». Строковые пары
     * «ключ / значение» идут подряд, поэтому читаем их по два.
     *
     * @return атрибуты OSM (поля {@code null}, если XDATA нет)
     */
    private OsmAttributes osmAttributes(CADEntity entity) {
        Object raw = entity.getProperties().get("xdata");
        if (!(raw instanceof Map<?, ?> xdata)) {
            return OsmAttributes.EMPTY;
        }
        Object osm = xdata.get(OSM_APP);
        if (!(osm instanceof List<?> entries)) {
            return OsmAttributes.EMPTY;
        }

        Map<String, String> attrs = new LinkedHashMap<>();
        for (int i = 0; i + 1 < entries.size(); i += 2) {
            Object keyObj = entries.get(i);
            Object valueObj = entries.get(i + 1);
            if (keyObj instanceof XDataEntry key && valueObj instanceof XDataEntry value
                    && key.code() == 1000 && OSM_KEYS.contains(key.value())) {
                attrs.put(key.value(), value.value());
            }
        }
        if (attrs.isEmpty()) {
            return OsmAttributes.EMPTY;
        }
        return new OsmAttributes(
                attrs.get("NAME"),
                attrs.get("TYPE"),
                attrs.get("HOUSE"),
                attrs.get("STREET"),
                attrs.get("OSMID"));
    }

    /** Человекочитаемое имя: NAME из XDATA, иначе слой, иначе «тип-handle». */
    private String polylineName(OsmAttributes osm, CADEntity entity) {
        if (osm.name != null && !osm.name.isBlank()) {
            return truncate(osm.name, 255);
        }
        String layer = layer(entity);
        if (!layer.isBlank()) {
            return truncate(layer, 255);
        }
        return entity.getType() + "-" + safeName(entity);
    }

    /** Собирает читаемое описание из типа, слоя, адреса и OSM-id. */
    private String buildDescription(OsmAttributes osm, CADEntity entity) {
        List<String> parts = new ArrayList<>();
        if (osm.type != null && !osm.type.isBlank()) {
            parts.add("Тип: " + osm.type);
        }
        String layer = layer(entity);
        if (!layer.isBlank()) {
            parts.add("Слой: " + layer);
        }
        if (osm.house != null && !osm.house.isBlank()) {
            parts.add("Дом: " + osm.house);
        }
        if (osm.street != null && !osm.street.isBlank()) {
            parts.add("Улица: " + osm.street);
        }
        if (osm.osmid != null && !osm.osmid.isBlank()) {
            parts.add("OSM: " + osm.osmid);
        }
        return truncate(String.join(" · ", parts), 2000);
    }

    /** Обрезает строку до {@code max} символов (ограничения колонок БД). */
    private String truncate(String value, int max) {
        return value != null && value.length() > max ? value.substring(0, max) : value;
    }

    /** Атрибутика объекта, извлечённая из XDATA приложения OSM2CDR. */
    private record OsmAttributes(
            String name,
            String type,
            String house,
            String street,
            String osmid
    ) {
        static final OsmAttributes EMPTY = new OsmAttributes(null, null, null, null, null);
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

    // ---------- Аннотации (TEXT / MTEXT) ----------

    /**
     * Преобразует текстовую надпись (TEXT/MTEXT) в сущность-аннотацию.
     *
     * <p>Точка вставки берётся из геометрии (JTS {@code Point}), текст, высота
     * и угол — из свойств {@code text}, {@code height}, {@code rotation}.
     */
    private void convertAnnotation(CADEntity entity,
                                   List<AnnotationRequest> out,
                                   List<String> warnings,
                                   boolean invertY,
                                   String coordOrder) {
        String text = stringProperty(entity, "text");
        if (text == null || text.isBlank()) {
            return;
        }
        Geometry geom = entity.geometry();
        if (!(geom instanceof org.locationtech.jts.geom.Point jtsPoint)) {
            warnings.add(entity.getType() + " без точки вставки, пропущен");
            return;
        }
        Coordinate c = jtsPoint.getCoordinate();
        double[] xyz = ordered(c.x, c.y, c.z, coordOrder);
        if (!isFinite(xyz)) {
            warnings.add(entity.getType() + " с недопустимыми координатами, пропущен");
            return;
        }
        out.add(new AnnotationRequest(
                text,
                xyz[0],
                applyY(xyz[1], invertY),
                xyz[2],
                numberProperty(entity, "height", 2.5),
                numberProperty(entity, "rotation", 0.0),
                layer(entity),
                colorHex(entity)));
    }

    // ---------- Растровая подложка (IMAGE) ----------

    /**
     * Преобразует растровую подложку (IMAGE) в сущность с геопривязкой.
     *
     * <p>Из геометрии (рамка {@code Polygon}) берутся углы подложки, из свойства
     * {@code imagePath} — путь к файлу изображения. Сами пиксели в DXF не встроены.
     */
    private void convertRasterImage(CADEntity entity,
                                    List<RasterImageRequest> out,
                                    List<String> warnings,
                                    boolean invertY,
                                    String coordOrder) {
        Geometry geom = entity.geometry();
        if (!(geom instanceof Polygon polygon)) {
            warnings.add("IMAGE без геометрии (рамки), пропущен");
            return;
        }
        List<Vertex> vertices = toVertices(
                polygon.getExteriorRing().getCoordinates(), invertY, coordOrder);
        if (vertices.size() < 3) {
            warnings.add("IMAGE с менее чем 3 допустимыми вершинами, пропущен");
            return;
        }
        out.add(new RasterImageRequest(
                "IMAGE-" + safeName(entity),
                stringProperty(entity, "imagePath"),
                layer(entity),
                vertices));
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

    /** Читает строковое свойство сущности; {@code null}, если его нет. */
    private String stringProperty(CADEntity entity, String key) {
        Object value = entity.getProperties().get(key);
        return value instanceof String s ? s : null;
    }

    /** Читает числовое свойство сущности; {@code fallback}, если его нет. */
    private double numberProperty(CADEntity entity, String key, double fallback) {
        Object value = entity.getProperties().get(key);
        return value instanceof Number n ? n.doubleValue() : fallback;
    }

    /** Цвет надписи в формате #RRGGBB (из trueColor/BYLAYER), иначе {@code null}. */
    private String colorHex(CADEntity entity) {
        Object rgb = entity.getProperties().get("colorRgb");
        if (rgb instanceof int[] arr && arr.length >= 3) {
            return String.format("#%02X%02X%02X", arr[0], arr[1], arr[2]);
        }
        return null;
    }

    /** Результат парсинга до сохранения в БД. */
    private record ParseOutcome(
            List<PointRequest> points,
            List<PolylineRequest> polylines,
            List<AnnotationRequest> annotations,
            List<RasterImageRequest> rasters,
            List<String> warnings
    ) {
        ParseOutcome {
            points = List.copyOf(points);
            polylines = List.copyOf(polylines);
            annotations = List.copyOf(annotations);
            rasters = List.copyOf(rasters);
            warnings = List.copyOf(warnings);
        }
    }
}