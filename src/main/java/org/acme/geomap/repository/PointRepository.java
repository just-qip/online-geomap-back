package org.acme.geomap.repository;

import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;

import org.acme.geomap.entity.Point;

import io.quarkus.hibernate.reactive.panache.Panache;
import io.quarkus.hibernate.reactive.panache.PanacheRepository;
import io.smallrye.mutiny.Uni;

/**
 * Репозиторий для {@link Point}.
 *
 * <p>Все методы возвращают {@link Uni} — расширение
 * {@code quarkus-hibernate-reactive-panache} уже является реактивным.
 */
@ApplicationScoped
public class PointRepository implements PanacheRepository<Point> {

    /**
     * Найти все точки в тайле {@code (tileX, tileY)}.
     *
     * @param tileX номер тайла по X
     * @param tileY номер тайла по Y
     * @return список точек; пустой список, если тайл пуст
     */
    public Uni<List<Point>> findByTile(int tileX, int tileY) {
        return find("tileX = ?1 and tileY = ?2", tileX, tileY).list();
    }

    /**
     * Найти точки в прямоугольнике (viewport).
     *
     * <p>Использует индекс {@code idx_point_xy} по {@code (x, y)}.
     *
     * @param minX  минимальная геодезическая X (восток)
     * @param maxX  максимальная геодезическая X
     * @param minY  минимальная геодезическая Y (север)
     * @param maxY  максимальная геодезическая Y
     * @param limit максимальное число возвращаемых точек (защита от перегрузки)
     * @return список точек в bbox, отсортированный по номеру
     */
    public Uni<List<Point>> findByBbox(double minX, double maxX,
                                       double minY, double maxY,
                                       int limit) {
        return find("x >= ?1 and x <= ?2 and y >= ?3 and y <= ?4 order by number",
                minX, maxX, minY, maxY)
                .range(0, limit)
                .list();
    }

    /**
     * Подсчитать количество точек в bbox — используется фронтом для решения,
     * запрашивать ли детали или переключиться на кластеризацию.
     *
     * @param minX минимальная геодезическая X
     * @param maxX максимальная геодезическая X
     * @param minY минимальная геодезическая Y
     * @param maxY максимальная геодезическая Y
     * @return количество точек
     */
    public Uni<Long> countByBbox(double minX, double maxX,
                                 double minY, double maxY) {
        return find("x >= ?1 and x <= ?2 and y >= ?3 and y <= ?4",
                minX, maxX, minY, maxY)
                .count();
    }

    /**
     * Статистика по тайлам: границы и количество точек в каждом тайле
     * (для обзора карты).
     *
     * @return список строк {@code [tileX, tileY, minX, maxX, minY, maxY, count]}
     */
    public Uni<List<Object[]>> tileStats() {
        return Panache.getSession().chain(session -> session
                .<Object[]>createNativeQuery(
                        "select tile_x, tile_y, min(x), max(x), min(y), max(y), count(*) "
                                + "from geomap.point group by tile_x, tile_y")
                .getResultList());
    }

    /**
     * Общие границы (bbox) всех точек.
     *
     * @return строка {@code [minX, maxX, minY, maxY]}; элементы {@code null}, если точек нет
     */
    public Uni<Object[]> bounds() {
        return Panache.getSession().chain(session -> session
                .<Object[]>createNativeQuery(
                        "select min(x), max(x), min(y), max(y) from geomap.point")
                .getSingleResultOrNull());
    }
}