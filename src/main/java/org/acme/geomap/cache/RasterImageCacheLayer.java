package org.acme.geomap.cache;

import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.NotFoundException;

import org.acme.geomap.dto.RasterImageRequest;
import org.acme.geomap.entity.RasterImage;
import org.acme.geomap.entity.Vertex;
import org.acme.geomap.repository.RasterImageRepository;

import io.quarkus.cache.CacheInvalidateAll;
import io.quarkus.cache.CacheKey;
import io.quarkus.cache.CacheResult;
import io.quarkus.hibernate.reactive.panache.Panache;
import io.quarkus.panache.common.Sort;
import io.smallrye.mutiny.Uni;

/**
 * Кэш-слой для {@link RasterImage}.
 */
@ApplicationScoped
public class RasterImageCacheLayer {

    /** Репозиторий для доступа к таблице {@code geomap.raster_image}. */
    @Inject
    RasterImageRepository repository;

    /** Список всех подложек. Кэшируется целиком. */
    @CacheResult(cacheName = "rasters")
    public Uni<List<RasterImage>> list() {
        return Panache.withSession(() ->
                repository.findAll(Sort.by("id")).list());
    }

    /**
     * Пакетное создание подложек (для импорта DXF).
     *
     * @param requests список запросов
     * @return созданные сущности (пустой список, если {@code requests} пуст)
     */
    @CacheInvalidateAll(cacheName = "rasters")
    @CacheInvalidateAll(cacheName = "overview")
    public Uni<List<RasterImage>> createBatch(List<RasterImageRequest> requests) {
        if (requests == null || requests.isEmpty()) {
            return Uni.createFrom().item(List.of());
        }
        return Panache.withTransaction(() -> {
            List<RasterImage> entities = requests.stream()
                    .map(req -> {
                        RasterImage r = new RasterImage();
                        apply(r, req);
                        return r;
                    })
                    .toList();
            return repository.persist(entities).replaceWith(entities);
        });
    }

    /** Удаление подложки. */
    @CacheInvalidateAll(cacheName = "rasters")
    @CacheInvalidateAll(cacheName = "overview")
    public Uni<Void> delete(@CacheKey Long id) {
        return Panache.withTransaction(() ->
                repository.findById(id)
                        .onItem().ifNull()
                        .failWith(() -> new NotFoundException("RasterImage " + id + " not found"))
                        .chain(repository::delete));
    }

    /** Переносит поля из запроса в сущность. */
    private void apply(RasterImage r, RasterImageRequest req) {
        r.name = req.name();
        r.path = req.path();
        r.layer = req.layer();
        r.vertices = req.vertices().stream()
                .map(v -> new Vertex(v.x(), v.y(), v.z()))
                .toList();
    }
}
