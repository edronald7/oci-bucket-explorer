package io.github.edronald7.ocibe.core.preview;

import io.github.edronald7.ocibe.core.i18n.I18n;
import io.github.edronald7.ocibe.core.oci.ObjectStorageService;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

/**
 * Descarga SOLO el footer de un parquet (unos KB) y lo coloca en un archivo disperso del mismo tamaño que el
 * original. DuckDB puede leer esquema y metadata de ese archivo sin necesitar los datos.
 */
public final class ParquetFooter {

    private ParquetFooter() {
    }

    public static Path fetch(ObjectStorageService os, String region, String bucket, String key, long size, Path target) throws IOException {
        if (size < 12) {
            throw new IOException(I18n.t("El archivo es demasiado pequeño para ser parquet"));
        }
        byte[] tail = os.readRange(region, bucket, key, size - 8, size - 1);
        long footerStart = footerStart(tail, size);
        byte[] footer = os.readRange(region, bucket, key, footerStart, size - 1);
        writeSparse(target, size, footerStart, footer);
        return target;
    }

    /** Escribe "PAR1" al inicio y el footer (+ longitud + "PAR1") al final de un archivo disperso de {@code size} bytes. */
    static void writeSparse(Path target, long size, long footerStart, byte[] footerAndTail) throws IOException {
        try (RandomAccessFile f = new RandomAccessFile(target.toFile(), "rw")) {
            f.setLength(0);
            f.write("PAR1".getBytes(StandardCharsets.US_ASCII));
            f.setLength(size); // disperso: no ocupa espacio real en disco
            f.seek(footerStart);
            f.write(footerAndTail);
        }
    }

    /** Posición donde empieza el footer, a partir de los últimos 8 bytes del archivo. */
    static long footerStart(byte[] last8, long size) throws IOException {
        if (!"PAR1".equals(new String(last8, 4, 4, StandardCharsets.US_ASCII))) {
            throw new IOException(I18n.t("No es un archivo parquet válido (falta la marca PAR1 al final)"));
        }
        int len = ByteBuffer.wrap(last8, 0, 4).order(ByteOrder.LITTLE_ENDIAN).getInt();
        if (len <= 0 || len > size - 12) {
            throw new IOException(I18n.t("Footer de parquet no válido"));
        }
        return size - 8 - len;
    }
}
