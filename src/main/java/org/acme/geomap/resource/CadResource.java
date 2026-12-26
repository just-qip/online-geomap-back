package org.acme.geomap.resource;

import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import org.acme.geomap.dto.DxfImportResultDto;
import org.acme.geomap.service.DxfImportService;
import org.jboss.resteasy.reactive.RestForm;
import org.jboss.resteasy.reactive.multipart.FileUpload;

import io.smallrye.mutiny.Uni;

/**
 * CAD-операции: импорт DXF.
 */
@Path("/api/cad")
@Produces(MediaType.APPLICATION_JSON)
public class CadResource {

    /** Сервис импорта DXF. */
    @Inject
    DxfImportService importService;

    /**
     * Принять DXF-файл и импортировать точки/линии.
     *
     * @param file                загруженный файл
     * @param invertY             если {@code true} — инвертировать ось Y (y → -y) при импорте.
     *                            Нужно, когда файл в математической/экранной системе координат
     *                            (Y растёт вниз), а база хранит геодезические координаты
     *                            (Y растёт вверх). По умолчанию {@code false}.
     * @param applyUnitConversion если {@code true} — переводить координаты из единиц $INSUNITS
     *                            в метры (nano-dxf). По умолчанию {@code false}: координаты
     *                            сохраняются как в файле, чтобы не терять масштаб чертежа.
     * @param coordOrder          порядок осей в DXF: как group code 10/20/30 соотносятся с
     *                            X/Y/Z. {@code XYZ} — стандарт AutoCAD. {@code ZXY} — если
     *                            первой в файле идёт высота (частая особенность геодезических
     *                            САПР). По умолчанию {@code XYZ}.
     * @return результат импорта
     */
    @POST
    @Path("/import")
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    @Produces(MediaType.APPLICATION_JSON)
    public Uni<DxfImportResultDto> importDxf(
            @RestForm FileUpload file,
            @RestForm @DefaultValue("false") boolean invertY,
            @RestForm @DefaultValue("false") boolean applyUnitConversion,
            @RestForm @DefaultValue("XYZ") String coordOrder) {
        return importService.importDxf(file, invertY, applyUnitConversion, coordOrder);
    }
}