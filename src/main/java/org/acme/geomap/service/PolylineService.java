package org.acme.geomap.service;

import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.NotFoundException;

import org.acme.geomap.cache.PolylineCacheLayer;
import org.acme.geomap.dto.PolylineDto;
import org.acme.geomap.dto.PolylineRequest;

import io.smallrye.mutiny.Uni;

/**
 * Сервисный слой для линий. Тонкий прокси над {@link PolylineCacheLayer}.
 */
@ApplicationScoped
public class PolylineService {

    /** Кэш-слой — единственная точка доступа к БД. */
    @Inject
    PolylineCacheLayer cache;

    /** Список всех линий. */
    public Uni<List<PolylineDto>> list() {
        return cache.list()
                .map(list -> list.stream().map(PolylineDto::from).toList());
    }

    /** Одна линия по id. */
    public Uni<PolylineDto> get(Long id) {
        return cache.get(id)
                .onItem().ifNull()
                .failWith(() -> new NotFoundException("Polyline " + id + " not found"))
                .map(PolylineDto::from);
    }

    /** Создание линии. */
    public Uni<PolylineDto> create(PolylineRequest req) {
        return cache.create(req).map(PolylineDto::from);
    }

    /** Обновление линии. */
    public Uni<PolylineDto> update(Long id, PolylineRequest req) {
        return cache.update(id, req).map(PolylineDto::from);
    }

    /** Удаление линии. */
    public Uni<Void> delete(Long id) {
        return cache.delete(id);
    }
}