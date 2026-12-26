package org.acme.geomap.resource;

import jakarta.inject.Inject;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;

import org.acme.geomap.dto.OverviewDto;
import org.acme.geomap.service.OverviewService;

import io.smallrye.mutiny.Uni;

/**
 * REST-ресурс обзорной информации для первой отрисовки карты.
 */
@Path("/api/overview")
@Produces(MediaType.APPLICATION_JSON)
public class OverviewResource {

    /** Сервисный слой. */
    @Inject
    OverviewService service;

    /**
     * Обзор: самые плотные тайлы и общие границы данных.
     *
     * @param limit сколько самых плотных тайлов вернуть
     *              (по умолчанию {@value OverviewService#DEFAULT_TOP_TILES})
     * @return DTO обзора
     */
    @GET
    @Produces(MediaType.APPLICATION_JSON)
    public Uni<OverviewDto> overview(@QueryParam("limit")
                                     @DefaultValue("10") int limit) {
        return service.overview(limit);
    }
}
