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

import org.acme.geomap.dto.AnnotationDto;
import org.acme.geomap.service.AnnotationService;

import io.smallrye.mutiny.Uni;

/**
 * REST-ресурс для текстовых надписей (TEXT / MTEXT из DXF).
 */
@Path("/api/annotations")
@Produces(MediaType.APPLICATION_JSON)
public class AnnotationResource {

    /** Сервисный слой. */
    @Inject
    AnnotationService service;

    /** Список всех надписей. */
    @GET
    @Produces(MediaType.APPLICATION_JSON)
    public Uni<List<AnnotationDto>> list() {
        return service.list();
    }

    /** Удаление надписи. */
    @DELETE
    @Path("/{id: \\d+}")
    @Produces(MediaType.APPLICATION_JSON)
    public Uni<Response> delete(@PathParam("id") Long id) {
        return service.delete(id)
                .replaceWith(Response.noContent().build());
    }
}
