-- Координата Z (высота) для точек.
-- По умолчанию 0 — для совместимости с уже засеянными строками.
ALTER TABLE geomap.point
    ADD COLUMN z DOUBLE PRECISION NOT NULL DEFAULT 0;