package org.acme.geomap.service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * Конвертер бинарного (binary) DXF в текстовый (ASCII) DXF.
 *
 * <p>Библиотека nano-dxf умеет читать только текстовый DXF, где группа — это
 * пара строк {@code code\nvalue\n}. Бинарный DXF хранит код группы как
 * 2-байтовый little-endian int, а значения — как null-terminated строки,
 * 8-байтовые {@code double}, целые фиксированной длины и т.д. Этот конвертер
 * раскладывает бинарный DXF обратно в текстовое представление.
 */
public final class BinaryDxfConverter {

    /** Стандартная сигнатура бинарного DXF (спецификация Autodesk). */
    private static final byte[] SENTINEL =
            "AutoCAD Binary DXF\r\n\u001a\u0000".getBytes(StandardCharsets.ISO_8859_1);

    private BinaryDxfConverter() {
    }

    /**
     * Похоже ли содержимое на бинарный DXF.
     *
     * <p>Признаки: стандартная сигнатура {@code AutoCAD Binary DXF}, либо
     * маркер версии {@code AC10xx} в самом начале файла (случай, когда
     * сигнатура утеряна/отрезана, а файл начинается со значения $ACADVER).
     *
     * @param data сырые байты файла
     * @return {@code true}, если файл бинарный DXF
     */
    public static boolean isBinaryDxf(byte[] data) {
        if (data.length >= SENTINEL.length
                && Arrays.equals(Arrays.copyOfRange(data, 0, SENTINEL.length), SENTINEL)) {
            return true;
        }
        return data.length >= 4
                && data[0] == 'A' && data[1] == 'C'
                && data[2] == '1' && data[3] == '0';
    }

    /**
     * Преобразует бинарный DXF в текстовый (ASCII) DXF.
     *
     * <p>Строковые значения записываются байт-в-байт (с сохранением исходной
     * кодировки), числовые — в текстовом представлении, которое понимает
     * nano-dxf.
     *
     * @param data сырые байты бинарного DXF
     * @return байты текстового DXF (строки {@code code\nvalue\n})
     * @throws IOException если содержимое не является бинарным DXF
     */
    public static byte[] toAscii(byte[] data) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();

        int pos;
        boolean headerSynthesized = false;
        if (data.length >= SENTINEL.length
                && Arrays.equals(Arrays.copyOfRange(data, 0, SENTINEL.length), SENTINEL)) {
            pos = SENTINEL.length;
        } else if (data.length >= 4
                && data[0] == 'A' && data[1] == 'C'
                && data[2] == '1' && data[3] == '0') {
            // Сигнатура утеряна: файл начинается со значения $ACADVER.
            // Достраиваем стандартный заголовок SECTION/HEADER/$ACADVER.
            pos = 0;
            headerSynthesized = true;
        } else {
            throw new IOException("Содержимое не является бинарным DXF");
        }

        if (headerSynthesized) {
            out.write(("0\nSECTION\n2\nHEADER\n9\n$ACADVER\n1\n")
                    .getBytes(StandardCharsets.ISO_8859_1));
            pos = writeString(out, data, pos);
        }

        while (pos + 2 <= data.length) {
            int code = (short) ((data[pos] & 0xFF) | ((data[pos + 1] & 0xFF) << 8));
            pos += 2;
            out.write((Integer.toString(code) + "\n").getBytes(StandardCharsets.US_ASCII));
            pos = writeValue(out, data, pos, code);
        }

        return out.toByteArray();
    }

    private static int writeValue(ByteArrayOutputStream out, byte[] data, int pos, int code)
            throws IOException {
        if (isString(code)) {
            return writeString(out, data, pos);
        }
        if (isDouble(code)) {
            return writeDouble(out, data, pos);
        }
        if (isInt16(code)) {
            return writeInt16(out, data, pos);
        }
        if (isInt32(code)) {
            return writeInt32(out, data, pos);
        }
        if (isInt64(code)) {
            return writeInt64(out, data, pos);
        }
        if (code >= 290 && code <= 299) {
            return writeByte(out, data, pos);
        }
        if (code >= 310 && code <= 319) {
            return writeBinaryChunk(out, data, pos);
        }
        // Неизвестный код — трактуем как строку (безопасное отступление).
        return writeString(out, data, pos);
    }

    private static boolean isString(int code) {
        return (code >= 0 && code <= 9)
                || code == 100 || code == 102 || code == 105
                || (code >= 300 && code <= 309)
                || (code >= 320 && code <= 369)
                || (code >= 390 && code <= 399)
                || (code >= 410 && code <= 419)
                || (code >= 430 && code <= 439)
                || (code >= 470 && code <= 481)
                || code == 999
                || (code >= 1000 && code <= 1009);
    }

    private static boolean isDouble(int code) {
        return (code >= 10 && code <= 59)
                || (code >= 110 && code <= 149)
                || (code >= 210 && code <= 239)
                || (code >= 460 && code <= 469)
                || (code >= 1010 && code <= 1059);
    }

    private static boolean isInt16(int code) {
        return (code >= 60 && code <= 79)
                || (code >= 170 && code <= 179)
                || (code >= 270 && code <= 289)
                || (code >= 370 && code <= 389)
                || (code >= 400 && code <= 409)
                || (code >= 1060 && code <= 1070);
    }

    private static boolean isInt32(int code) {
        return (code >= 90 && code <= 99)
                || (code >= 420 && code <= 429)
                || (code >= 440 && code <= 459)
                || code == 1071;
    }

    private static boolean isInt64(int code) {
        return code >= 160 && code <= 169;
    }

    private static int writeString(ByteArrayOutputStream out, byte[] data, int pos) {
        int end = pos;
        while (end < data.length && data[end] != 0) {
            end++;
        }
        out.write(data, pos, end - pos);
        out.write('\n');
        return Math.min(end + 1, data.length);
    }

    private static int writeDouble(ByteArrayOutputStream out, byte[] data, int pos)
            throws IOException {
        if (pos + 8 > data.length) {
            return data.length;
        }
        double value = ByteBuffer.wrap(data, pos, 8)
                .order(ByteOrder.LITTLE_ENDIAN).getDouble();
        out.write((Double.toString(value) + "\n").getBytes(StandardCharsets.US_ASCII));
        return pos + 8;
    }

    private static int writeInt16(ByteArrayOutputStream out, byte[] data, int pos)
            throws IOException {
        if (pos + 2 > data.length) {
            return data.length;
        }
        short value = (short) ((data[pos] & 0xFF) | ((data[pos + 1] & 0xFF) << 8));
        out.write((Integer.toString(value) + "\n").getBytes(StandardCharsets.US_ASCII));
        return pos + 2;
    }

    private static int writeInt32(ByteArrayOutputStream out, byte[] data, int pos)
            throws IOException {
        if (pos + 4 > data.length) {
            return data.length;
        }
        int value = (data[pos] & 0xFF) | ((data[pos + 1] & 0xFF) << 8)
                | ((data[pos + 2] & 0xFF) << 16) | ((data[pos + 3] & 0xFF) << 24);
        out.write((Integer.toString(value) + "\n").getBytes(StandardCharsets.US_ASCII));
        return pos + 4;
    }

    private static int writeInt64(ByteArrayOutputStream out, byte[] data, int pos)
            throws IOException {
        if (pos + 8 > data.length) {
            return data.length;
        }
        long value = ByteBuffer.wrap(data, pos, 8)
                .order(ByteOrder.LITTLE_ENDIAN).getLong();
        out.write((Long.toString(value) + "\n").getBytes(StandardCharsets.US_ASCII));
        return pos + 8;
    }

    private static int writeByte(ByteArrayOutputStream out, byte[] data, int pos)
            throws IOException {
        if (pos >= data.length) {
            return data.length;
        }
        out.write((Integer.toString(data[pos] & 0xFF) + "\n")
                .getBytes(StandardCharsets.US_ASCII));
        return pos + 1;
    }

    private static int writeBinaryChunk(ByteArrayOutputStream out, byte[] data, int pos)
            throws IOException {
        if (pos >= data.length) {
            return data.length;
        }
        int length = data[pos] & 0xFF;
        pos++;
        int end = Math.min(pos + length, data.length);
        StringBuilder hex = new StringBuilder(length * 2);
        for (int i = pos; i < end; i++) {
            hex.append(String.format("%02X", data[i] & 0xFF));
        }
        out.write((hex + "\n").getBytes(StandardCharsets.US_ASCII));
        return end;
    }
}

