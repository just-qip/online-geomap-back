package org.acme.geomap.resource;

import java.util.List;

import jakarta.inject.Inject;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import org.acme.geomap.dto.RasterImageDto;
import org.acme.geomap.service.RasterImageService;

import io.smallrye.mutiny.Uni;

/**
 * REST-ресурс для растровых подложек (IMAGE из DXF).
 */
@Path("/api/rasters")
@Produces(MediaType.APPLICATION_JSON)
public class RasterImageResource {

    /** Сервисный слой. */
    @Inject
    RasterImageService service;

    /** Список всех подложек. */
    @GET
    @Produces(MediaType.APPLICATION_JSON)
    public Uni<List<RasterImageDto>> list() {
        return service.list();
    }

    /** Удаление подложки. */
    @DELETE
    @Path("/{id: \\d+}")
    @Produces(MediaType.APPLICATION_JSON)
    public Uni<Response> delete(@PathParam("id") Long id) {
        return service.delete(id)
                .replaceWith(Response.noContent().build());
    }
}
