package org.acme.geomap.repository;

import jakarta.enterprise.context.ApplicationScoped;

import org.acme.geomap.entity.RasterImage;

import io.quarkus.hibernate.reactive.panache.PanacheRepository;

/**
 * Репозиторий для {@link RasterImage}.
 */
@ApplicationScoped
public class RasterImageRepository implements PanacheRepository<RasterImage> {
}
