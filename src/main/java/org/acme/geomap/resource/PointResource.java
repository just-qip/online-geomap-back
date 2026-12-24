package org.acme.geomap.resource;

import java.util.List;

import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import org.acme.geomap.dto.PointDto;
import org.acme.geomap.dto.PointRequest;
import org.acme.geomap.service.PointService;

import io.smallrye.mutiny.Uni;

/**
 * REST-ресурс для работы с точками геодезической карты.
 *
 * <p>Аннотации {@code @Produces} / {@code @Consumes} продублированы на каждом
 * методе явно — для соответствия требованиям SAST-сканеров (защита от
 * content-type confusion и неявных дефолтов).
 *
 * <p>Пути сгруппированы так, чтобы {@code /bbox} и {@code /tile/*} не
 * перехватывались {@code /{id}} (см. регексп на {@link #get(Long)}).
 */
@Path("/api/points")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class PointResource {

    /** Сервисный слой. */
    @Inject
    PointService service;

    /**
     * Точки в тайле.
     *
     * @param tx номер тайла по X
     * @param ty номер тайла по Y
     * @return список точек
     */
    @GET
    @Path("/tile/{tx}/{ty}")
    @Produces(MediaType.APPLICATION_JSON)
    public Uni<List<PointDto>> byTile(@PathParam("tx") int tx,
                                      @PathParam("ty") int ty) {
        return service.byTile(tx, ty);
    }

    /**
     * Точки в bbox (viewport).
     *
     * @param minX  минимальная X
     * @param maxX  максимальная X
     * @param minY  минимальная Y
     * @param maxY  максимальная Y
     * @param limit лимит (по умолчанию {@value PointService#DEFAULT_BBOX_LIMIT})
     * @return список точек
     */
    @GET
    @Path("/bbox")
    @Produces(MediaType.APPLICATION_JSON)
    public Uni<List<PointDto>> byBbox(@QueryParam("minX") double minX,
                                      @QueryParam("maxX") double maxX,
                                      @QueryParam("minY") double minY,
                                      @QueryParam("maxY") double maxY,
                                      @QueryParam("limit")
                                      @DefaultValue("5000") int limit) {
        return service.byBbox(minX, maxX, minY, maxY, limit);
    }

    /**
     * Количество точек в bbox.
     *
     * @param minX минимальная X
     * @param maxX максимальная X
     * @param minY минимальная Y
     * @param maxY максимальная Y
     * @return количество
     */
    @GET
    @Path("/bbox/count")
    @Produces(MediaType.APPLICATION_JSON)
    public Uni<Long> countByBbox(@QueryParam("minX") double minX,
                                 @QueryParam("maxX") double maxX,
                                 @QueryParam("minY") double minY,
                                 @QueryParam("maxY") double maxY) {
        return service.countByBbox(minX, maxX, minY, maxY);
    }

    /**
     * Одна точка по id.
     *
     * @param id первичный ключ (только цифры — регексп защищает от коллизий с /bbox и /tile)
     * @return DTO точки
     */
    @GET
    @Path("/{id: \\d+}")
    @Produces(MediaType.APPLICATION_JSON)
    public Uni<PointDto> get(@PathParam("id") Long id) {
        return service.get(id);
    }

    /**
     * Создание точки.
     *
     * @param req валидированный запрос
     * @return 201 CREATED с DTO созданной точки
     */
    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    public Uni<Response> create(@Valid PointRequest req) {
        return service.create(req)
                .map(dto -> Response.status(Response.Status.CREATED).entity(dto).build());
    }

    /**
     * Обновление точки.
     *
     * @param id  первичный ключ
     * @param req валидированный запрос
     * @return DTO обновлённой точки
     */
    @PUT
    @Path("/{id: \\d+}")
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    public Uni<PointDto> update(@PathParam("id") Long id,
                                @Valid PointRequest req) {
        return service.update(id, req);
    }

    /**
     * Удаление точки.
     *
     * @param id первичный ключ
     * @return 204 NO CONTENT
     */
    @DELETE
    @Path("/{id: \\d+}")
    @Produces(MediaType.APPLICATION_JSON)
    public Uni<Response> delete(@PathParam("id") Long id) {
        return service.delete(id)
                .replaceWith(Response.noContent().build());
    }
}