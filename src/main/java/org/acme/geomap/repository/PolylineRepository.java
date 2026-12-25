package org.acme.geomap.repository;

import jakarta.enterprise.context.ApplicationScoped;

import org.acme.geomap.entity.Polyline;

import io.quarkus.hibernate.reactive.panache.PanacheRepository;

/**
 * Репозиторий для {@link Polyline}.
 */
@ApplicationScoped
public class PolylineRepository implements PanacheRepository<Polyline> {
}