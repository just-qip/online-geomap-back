package org.acme.geomap.entity;

/**
 * Стиль линии в терминах AutoCAD/DXF.
 *
 * <p>Все поля опциональны — если поле {@code null}, применяется дефолт
 * при рендере. {@code trueColor} имеет приоритет над {@code aciColor}.
 *
 * @param linetype        имя типа линии из таблицы LTYPE (например, {@code DASHED})
 * @param aciColor        индекс цвета AutoCAD (1..255); {@code null} = BYLAYER
 * @param trueColor       цвет в формате {@code #RRGGBB}; приоритетнее {@code aciColor}
 * @param lineweight      толщина в 1/100 мм (например, {@code 25} = 0.25 мм)
 * @param linetypeScale   множитель паттерна штрихов, по умолчанию {@code 1.0}
 */
public record LineStyle(
        String linetype,
        Integer aciColor,
        String trueColor,
        Integer lineweight,
        Double linetypeScale
) {
}