package org.acme.geomap.service;

import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.acme.geomap.cache.AnnotationCacheLayer;
import org.acme.geomap.dto.AnnotationDto;

import io.smallrye.mutiny.Uni;

/**
 * Сервисный слой для текстовых надписей.
 */
@ApplicationScoped
public class AnnotationService {

    /** Кэш-слой — единственная точка доступа к БД. */
    @Inject
    AnnotationCacheLayer cache;

    /** Список всех надписей. */
    public Uni<List<AnnotationDto>> list() {
        return cache.list()
                .map(list -> list.stream().map(AnnotationDto::from).toList());
    }

    /** Удаление надписи. */
    public Uni<Void> delete(Long id) {
        return cache.delete(id);
    }
}
