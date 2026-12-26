package org.acme.geomap.cache;

import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.NotFoundException;

import org.acme.geomap.dto.AnnotationRequest;
import org.acme.geomap.entity.Annotation;
import org.acme.geomap.repository.AnnotationRepository;

import io.quarkus.cache.CacheInvalidateAll;
import io.quarkus.cache.CacheKey;
import io.quarkus.cache.CacheResult;
import io.quarkus.hibernate.reactive.panache.Panache;
import io.quarkus.panache.common.Sort;
import io.smallrye.mutiny.Uni;

/**
 * Кэш-слой для {@link Annotation}.
 */
@ApplicationScoped
public class AnnotationCacheLayer {

    /** Репозиторий для доступа к таблице {@code geomap.annotation}. */
    @Inject
    AnnotationRepository repository;

    /** Список всех надписей. Кэшируется целиком. */
    @CacheResult(cacheName = "annotations")
    public Uni<List<Annotation>> list() {
        return Panache.withSession(() ->
                repository.findAll(Sort.by("id")).list());
    }

    /**
     * Пакетное создание надписей (для импорта DXF).
     *
     * @param requests список запросов
     * @return созданные сущности (пустой список, если {@code requests} пуст)
     */
    @CacheInvalidateAll(cacheName = "annotations")
    @CacheInvalidateAll(cacheName = "overview")
    public Uni<List<Annotation>> createBatch(List<AnnotationRequest> requests) {
        if (requests == null || requests.isEmpty()) {
            return Uni.createFrom().item(List.of());
        }
        return Panache.withTransaction(() -> {
            List<Annotation> entities = requests.stream()
                    .map(req -> {
                        Annotation a = new Annotation();
                        apply(a, req);
                        return a;
                    })
                    .toList();
            return repository.persist(entities).replaceWith(entities);
        });
    }

    /** Общие границы всех надписей (для обзора карты). */
    public Uni<Object[]> bounds() {
        return Panache.withSession(() -> repository.bounds());
    }

    /** Удаление надписи. */
    @CacheInvalidateAll(cacheName = "annotations")
    @CacheInvalidateAll(cacheName = "overview")
    public Uni<Void> delete(@CacheKey Long id) {
        return Panache.withTransaction(() ->
                repository.findById(id)
                        .onItem().ifNull()
                        .failWith(() -> new NotFoundException("Annotation " + id + " not found"))
                        .chain(repository::delete));
    }

    /** Переносит поля из запроса в сущность. */
    private void apply(Annotation a, AnnotationRequest req) {
        a.content = req.content();
        a.x = req.x();
        a.y = req.y();
        a.z = req.z();
        a.height = req.height();
        a.rotation = req.rotation();
        a.layer = req.layer();
        a.color = req.color();
    }
}
