package org.acme.geomap.resource;

import java.util.List;

import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import org.acme.geomap.dto.PolylineDto;
import org.acme.geomap.dto.PolylineRequest;
import org.acme.geomap.service.PolylineService;

import io.smallrye.mutiny.Uni;

/**
 * REST-ресурс для работы с линиями.
 *
 * <p>{@code @Produces} / {@code @Consumes} указаны явно на каждом методе
 * (требование SAST-сканеров).
 */
@Path("/api/polylines")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class PolylineResource {

    /** Сервисный слой. */
    @Inject
    PolylineService service;

    /** Список всех линий. */
    @GET
    @Produces(MediaType.APPLICATION_JSON)
    public Uni<List<PolylineDto>> list() {
        return service.list();
    }

    /** Одна линия по id. */
    @GET
    @Path("/{id: \\d+}")
    @Produces(MediaType.APPLICATION_JSON)
    public Uni<PolylineDto> get(@PathParam("id") Long id) {
        return service.get(id);
    }

    /** Создание линии. */
    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    public Uni<Response> create(@Valid PolylineRequest req) {
        return service.create(req)
                .map(dto -> Response.status(Response.Status.CREATED).entity(dto).build());
    }

    /** Обновление линии. */
    @PUT
    @Path("/{id: \\d+}")
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    public Uni<PolylineDto> update(@PathParam("id") Long id,
                                   @Valid PolylineRequest req) {
        return service.update(id, req);
    }

    /** Удаление линии. */
    @DELETE
    @Path("/{id: \\d+}")
    @Produces(MediaType.APPLICATION_JSON)
    public Uni<Response> delete(@PathParam("id") Long id) {
        return service.delete(id)
                .replaceWith(Response.noContent().build());
    }
}