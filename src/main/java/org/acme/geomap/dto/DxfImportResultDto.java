package org.acme.geomap.dto;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Результат импорта DXF.
 *
 * @param points    сколько точек создано
 * @param polylines сколько линий создано
 * @param texts     сколько текстовых надписей создано
 * @param rasters   сколько растровых подложек создано
 * @param warnings  предупреждения парсера (пустой список — всё ок)
 */
public record DxfImportResultDto(
        int points,
        int polylines,
        int texts,
        int rasters,
        List<String> warnings
) {

    /**
     * Защитная копия списка предупреждений.
     * Устраняет предупреждение SpotBugs EI_EXPOSE_REP2.
     */
    public DxfImportResultDto {
        warnings = warnings == null
                ? List.of()
                : List.copyOf(new ArrayList<>(warnings));
    }

    /**
     * Возвращаем неизменяемое представление.
     * Устраняет предупреждение SpotBugs EI_EXPOSE_REP.
     */
    @Override
    public List<String> warnings() {
        return Collections.unmodifiableList(warnings);
    }
}