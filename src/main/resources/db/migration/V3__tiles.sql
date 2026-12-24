-- Вычисляемые колонки тайла. Размер тайла зафиксирован (1000 ед.);
-- изменение размера — новая миграция с пересозданием колонок.

ALTER TABLE geomap.point
    ADD COLUMN tile_x INTEGER GENERATED ALWAYS AS (floor(x / 1000.0)::integer) STORED,
    ADD COLUMN tile_y INTEGER GENERATED ALWAYS AS (floor(y / 1000.0)::integer) STORED;

CREATE INDEX idx_point_tile ON geomap.point (tile_x, tile_y);