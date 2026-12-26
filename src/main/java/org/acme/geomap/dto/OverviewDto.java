package org.acme.geomap.dto;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Обзорная информация для первой отрисовки карты.
 *
 * <p>Эндпоинт обзора вызывается фронтендом первым: он возвращает самые
 * плотные тайлы (чтобы начать отрисовку с них) и общие границы данных
 * (чтобы выбрать подходящий масштаб).
 *
 * @param bounds         общие границы всех точек и линий; {@code null}, если данных нет
 * @param topTiles       самые плотные тайлы, отсортированные по убыванию {@code totalCount}
 * @param totalPoints    всего точек
 * @param totalPolylines всего линий
 * @param tileSize       размер тайла в геодезических единицах
 */
public record OverviewDto(
        BoundsDto bounds,
        List<TileDensityDto> topTiles,
        long totalPoints,
        long totalPolylines,
        int tileSize
) {

    /** Защитная копия списка тайлов (устраняет EI_EXPOSE_REP2). */
    public OverviewDto {
        topTiles = topTiles == null
                ? List.of()
                : List.copyOf(new ArrayList<>(topTiles));
    }

    /** Возвращаем неизменяемое представление (устраняет EI_EXPOSE_REP). */
    @Override
    public List<TileDensityDto> topTiles() {
        return Collections.unmodifiableList(topTiles);
    }
}
