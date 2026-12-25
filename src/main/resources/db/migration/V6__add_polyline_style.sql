-- Стиль линии в терминах AutoCAD/DXF (linetype, aciColor, trueColor, lineweight, linetypeScale).
-- Опционально: NULL = стиль по умолчанию при рендере.
ALTER TABLE geomap.polyline
    ADD COLUMN style JSONB;