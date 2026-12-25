package org.acme.geomap.dto;

import java.util.List;

/**
 * Результат импорта DXF.
 *
 * @param points    сколько точек создано
 * @param polylines сколько линий создано
 * @param warnings  предупреждения парсера (пустой список — всё ок)
 */
public record DxfImportResultDto(
        int points,
        int polylines,
        List<String> warnings
) {
}