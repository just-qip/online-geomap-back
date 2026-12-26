package org.acme.geomap.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.nanodxf.CADParser;
import com.nanodxf.ParseResult;
import com.nanodxf.entity.CADEntity;

/**
 * Проверяет конвертер бинарного DXF в текстовый.
 */
class BinaryDxfConverterTest {

    private static final byte[] SENTINEL =
            "AutoCAD Binary DXF\r\n\u001a\u0000".getBytes(StandardCharsets.ISO_8859_1);

    @Test
    void detectsBinaryBySentinel() {
        assertTrue(BinaryDxfConverter.isBinaryDxf(SENTINEL));
    }

    @Test
    void detectsBinaryByVersionMarker() {
        assertTrue(BinaryDxfConverter.isBinaryDxf("AC1018".getBytes(StandardCharsets.US_ASCII)));
    }

    @Test
    void doesNotDetectAsciiAsBinary() {
        byte[] ascii = "0\nSECTION\n2\nENTITIES\n".getBytes(StandardCharsets.US_ASCII);
        assertFalse(BinaryDxfConverter.isBinaryDxf(ascii));
    }

    @Test
    void convertsBinaryWithSentinelAndNanoDxfParsesIt() throws Exception {
        ByteArrayOutputStream bin = new ByteArrayOutputStream();
        bin.write(SENTINEL);
        bin.write(group(0, "SECTION"));
        bin.write(group(2, "ENTITIES"));
        bin.write(group(0, "POINT"));
        bin.write(group(8, "0"));
        bin.write(group(10, 1.5));
        bin.write(group(20, 2.5));
        bin.write(group(30, 3.5));
        bin.write(group(0, "LINE"));
        bin.write(group(8, "0"));
        bin.write(group(10, 0.0));
        bin.write(group(20, 0.0));
        bin.write(group(30, 0.0));
        bin.write(group(11, 10.0));
        bin.write(group(21, 20.0));
        bin.write(group(31, 30.0));
        bin.write(group(0, "ENDSEC"));
        bin.write(group(0, "EOF"));

        byte[] ascii = BinaryDxfConverter.toAscii(bin.toByteArray());
        String text = new String(ascii, StandardCharsets.US_ASCII);
        assertTrue(text.contains("0\nSECTION\n"));
        assertTrue(text.contains("0\nPOINT\n"));
        assertTrue(text.contains("10\n1.5\n"));
        assertTrue(text.contains("20\n2.5\n"));
        assertTrue(text.contains("30\n3.5\n"));
        assertTrue(text.contains("0\nLINE\n"));
        assertTrue(text.contains("11\n10.0\n"));

        assertEquals(List.of("POINT", "LINE"), entityTypes(ascii));
    }

    @Test
    void convertsBinaryWithoutSentinel() throws Exception {
        // Файл, у которого утеряны сигнатура и заголовок SECTION/HEADER/$ACADVER:
        // начинается прямо со значения $ACADVER.
        ByteArrayOutputStream bin = new ByteArrayOutputStream();
        bin.write("AC1018".getBytes(StandardCharsets.US_ASCII));
        bin.write(0);
        bin.write(group(70, 70)); // $ACADMAINTVER
        bin.write(group(0, "ENDSEC"));
        bin.write(group(0, "SECTION"));
        bin.write(group(2, "ENTITIES"));
        bin.write(group(0, "POINT"));
        bin.write(group(8, "0"));
        bin.write(group(10, 7.25));
        bin.write(group(20, 8.5));
        bin.write(group(30, 0.0));
        bin.write(group(0, "ENDSEC"));
        bin.write(group(0, "EOF"));

        byte[] ascii = BinaryDxfConverter.toAscii(bin.toByteArray());
        String text = new String(ascii, StandardCharsets.US_ASCII);
        assertTrue(text.startsWith("0\nSECTION\n2\nHEADER\n9\n$ACADVER\n1\nAC1018\n"));
        assertTrue(text.contains("0\nPOINT\n"));
        assertTrue(text.contains("10\n7.25\n"));

        assertEquals(List.of("POINT"), entityTypes(ascii));
    }

    /** Преобразует ASCII-DXF во временный файл и парсит его nano-dxf. */
    private List<String> entityTypes(byte[] ascii) throws Exception {
        Path tmp = Files.createTempFile("dxf-test-", ".dxf");
        try {
            Files.write(tmp, ascii);
            ParseResult result = new CADParser().parse(tmp);
            return result.getEntities().stream().map(CADEntity::getType).toList();
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    private static byte[] group(int code, String value) {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        b.write(code & 0xFF);
        b.write((code >> 8) & 0xFF);
        b.write(value.getBytes(StandardCharsets.ISO_8859_1), 0, value.length());
        b.write(0);
        return b.toByteArray();
    }

    private static byte[] group(int code, double value) {
        byte[] d = new byte[8];
        ByteBuffer.wrap(d).order(ByteOrder.LITTLE_ENDIAN).putDouble(value);
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        b.write(code & 0xFF);
        b.write((code >> 8) & 0xFF);
        b.write(d, 0, d.length);
        return b.toByteArray();
    }

    private static byte[] group(int code, int value) {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        b.write(code & 0xFF);
        b.write((code >> 8) & 0xFF);
        b.write(value & 0xFF);
        b.write((value >> 8) & 0xFF);
        return b.toByteArray();
    }
}
