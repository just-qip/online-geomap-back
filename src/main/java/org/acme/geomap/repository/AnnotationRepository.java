package org.acme.geomap.repository;

import jakarta.enterprise.context.ApplicationScoped;

import org.acme.geomap.entity.Annotation;

import io.quarkus.hibernate.reactive.panache.Panache;
import io.quarkus.hibernate.reactive.panache.PanacheRepository;
import io.smallrye.mutiny.Uni;

/**
 * Репозиторий для {@link Annotation}.
 */
@ApplicationScoped
public class AnnotationRepository implements PanacheRepository<Annotation> {

    /**
     * Общие границы всех надписей (для обзора карты).
     *
     * @return строка {@code [minX, maxX, minY, maxY]}; элементы {@code null}, если надписей нет
     */
    public Uni<Object[]> bounds() {
        return Panache.getSession().chain(session -> session
                .<Object[]>createNativeQuery(
                        "select min(x), max(x), min(y), max(y) from geomap.annotation")
                .getSingleResultOrNull());
    }
}
