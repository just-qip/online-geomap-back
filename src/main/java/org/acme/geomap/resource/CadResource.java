package org.acme.geomap.resource;

import java.util.List;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import org.acme.geomap.dto.DxfImportResultDto;
import org.jboss.resteasy.reactive.RestForm;
import org.jboss.resteasy.reactive.multipart.FileUpload;

import io.smallrye.mutiny.Uni;

/**
 * CAD-операции: импорт/экспорт DXF.
 *
 * <p>Сейчас — заглушка: файл принимается, возвращается ответ
 * с предупреждением «не реализовано». Реальный парсинг DXF
 * (POINT, LINE, LWPOLYLINE, LTYPE, LAYER, BYLAYER-наследование)
 * — следующий шаг.
 */
@Path("/api/cad")
@Produces(MediaType.APPLICATION_JSON)
public class CadResource {

    /**
     * Принять DXF-файл и вернуть статистику импорта.
     *
     * @param file загруженный файл
     * @return счётчики и предупреждения
     */
    @POST
    @Path("/import")
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    @Produces(MediaType.APPLICATION_JSON)
    public Uni<DxfImportResultDto> importDxf(@RestForm FileUpload file) {
        // TODO: реальный парсинг DXF (dxf4j / собственная реализация)
        String info = String.format(
                "DXF-парсинг пока не реализован. Принят файл: %s (%d байт)",
                file.fileName(), file.size());
        return Uni.createFrom().item(new DxfImportResultDto(
                0,
                0,
                List.of(info)
        ));
    }
}