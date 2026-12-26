package org.acme.geomap.service;

import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.acme.geomap.cache.RasterImageCacheLayer;
import org.acme.geomap.dto.RasterImageDto;

import io.smallrye.mutiny.Uni;

/**
 * Сервисный слой для растровых подложек.
 */
@ApplicationScoped
public class RasterImageService {

    /** Кэш-слой — единственная точка доступа к БД. */
    @Inject
    RasterImageCacheLayer cache;

    /** Список всех подложек. */
    public Uni<List<RasterImageDto>> list() {
        return cache.list()
                .map(list -> list.stream().map(RasterImageDto::from).toList());
    }

    /** Удаление подложки. */
    public Uni<Void> delete(Long id) {
        return cache.delete(id);
    }
}
