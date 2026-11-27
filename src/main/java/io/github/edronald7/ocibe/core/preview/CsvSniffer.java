package io.github.edronald7.ocibe.core.preview;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;

/**
 * Detección de separador, encoding, comillas, decimal y cabecera a partir de una muestra del archivo.
 */
public final class CsvSniffer {

    public static final char NO_DELIMITER = 0;

    public record CsvOptions(char delimiter, String encoding, char quote, char decimal, boolean header) {
        public CsvOptions withDelimiter(char d) { return new CsvOptions(d, encoding, quote, decimal, header); }
        public CsvOptions withEncoding(String e) { return new CsvOptions(delimiter, e, quote, decimal, header); }
        public CsvOptions withQuote(char q) { return new CsvOptions(delimiter, encoding, q, decimal, header); }
        public CsvOptions withDecimal(char d) { return new CsvOptions(delimiter, encoding, quote, d, header); }
        public CsvOptions withHeader(boolean h) { return new CsvOptions(delimiter, encoding, quote, decimal, h); }
        public boolean plainText() { return delimiter == NO_DELIMITER; }
    }

    public record Sample(List<String> lines, CsvOptions detected) {
    }

    private static final char[] CANDIDATES = {';', ',', '\t', '|'};
    private static final Pattern COMMA_DECIMAL = Pattern.compile("(?<![\\d.,])\\d+,\\d{1,6}(?![\\d.,])");
    private static final Pattern DOT_DECIMAL = Pattern.compile("(?<![\\d.,])\\d+\\.\\d{1,6}(?![\\d.,])");

    private CsvSniffer() {
    }

    public static boolean isGzip(Path p) {
        return p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".gz");
    }

    /** Lee hasta {@code maxBytes} descomprimidos del inicio del archivo. */
    public static byte[] head(Path file, int maxBytes) throws IOException {
        try (InputStream raw = Files.newInputStream(file);
             InputStream in = isGzip(file) ? new GZIPInputStream(raw) : raw) {
            return in.readNBytes(maxBytes);
        }
    }

    public static Sample sniff(Path file, int maxLines) throws IOException {
        byte[] bytes = head(file, 256 * 1024);
        String encoding = isValidUtf8(bytes) ? "UTF-8" : "ISO-8859-1";
        List<String> lines = decodeLines(bytes, encoding, Math.max(maxLines, 200));

        char best = NO_DELIMITER;
        double bestScore = 0;
        for (char c : CANDIDATES) {
            double score = score(lines, c);
            if (score > bestScore) {
                bestScore = score;
                best = c;
            }
        }
        char quote = countChar(lines, '"') >= countChar(lines, '\'') ? '"' : '\'';
        char decimal = guessDecimal(lines, best);
        boolean header = guessHeader(lines, best, quote);
        List<String> firstLines = lines.subList(0, Math.min(maxLines, lines.size()));
        return new Sample(new ArrayList<>(firstLines), new CsvOptions(best, encoding, quote, decimal, header));
    }

    public static List<String> decodeLines(byte[] bytes, String encoding, int maxLines) {
        String text = new String(bytes, Charset.forName(encoding));
        if (!text.isEmpty() && text.charAt(0) == '﻿') {
            text = text.substring(1);
        }
        List<String> out = new ArrayList<>();
        for (String l : text.split("\r?\n", -1)) {
            if (out.size() >= maxLines) {
                break;
            }
            out.add(l);
        }
        // La última línea puede estar cortada por el límite de bytes
        if (out.size() > 1 && bytes.length >= 256 * 1024) {
            out.remove(out.size() - 1);
        }
        while (!out.isEmpty() && out.get(out.size() - 1).isEmpty()) {
            out.remove(out.size() - 1);
        }
        return out;
    }

    /** Divide una línea respetando comillas (suficiente para la vista previa). */
    public static List<String> split(String line, char delimiter, char quote) {
        List<String> out = new ArrayList<>();
        if (delimiter == NO_DELIMITER) {
            out.add(line);
            return out;
        }
        StringBuilder cur = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (ch == quote) {
                if (inQuotes && i + 1 < line.length() && line.charAt(i + 1) == quote) {
                    cur.append(ch);
                    i++;
                } else {
                    inQuotes = !inQuotes;
                }
            } else if (ch == delimiter && !inQuotes) {
                out.add(cur.toString());
                cur.setLength(0);
            } else {
                cur.append(ch);
            }
        }
        out.add(cur.toString());
        return out;
    }

    private static boolean isValidUtf8(byte[] bytes) {
        int len = bytes.length;
        // no penalizar un carácter multibyte cortado al final de la muestra
        for (int i = 0; i < 3 && len > 0 && (bytes[len - 1] & 0xC0) == 0x80; i++) {
            len--;
        }
        if (len > 0 && (bytes[len - 1] & 0xC0) == 0xC0) {
            len--;
        }
        try {
            StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes, 0, len));
            return true;
        } catch (CharacterCodingException e) {
            return false;
        }
    }

    /** Puntuación: muchas columnas y el mismo número en todas las filas. */
    private static double score(List<String> lines, char c) {
        if (lines.isEmpty()) {
            return 0;
        }
        int first = -1;
        int consistent = 0;
        int n = 0;
        for (String l : lines) {
            if (l.isBlank()) {
                continue;
            }
            int cols = split(l, c, '"').size();
            if (first < 0) {
                first = cols;
            }
            if (cols == first) {
                consistent++;
            }
            n++;
        }
        if (first <= 1 || n == 0) {
            return 0;
        }
        return (consistent / (double) n) * Math.log(first + 1);
    }

    private static int countChar(List<String> lines, char c) {
        int n = 0;
        for (String l : lines) {
            for (int i = 0; i < l.length(); i++) {
                if (l.charAt(i) == c) {
                    n++;
                }
            }
        }
        return n;
    }

    private static char guessDecimal(List<String> lines, char delimiter) {
        if (delimiter == ',') {
            return '.';
        }
        int comma = 0;
        int dot = 0;
        for (String l : lines) {
            for (String cell : split(l, delimiter, '"')) {
                String t = cell.trim();
                Matcher mc = COMMA_DECIMAL.matcher(t);
                Matcher md = DOT_DECIMAL.matcher(t);
                if (mc.matches()) {
                    comma++;
                } else if (md.matches()) {
                    dot++;
                }
            }
        }
        return comma > dot ? ',' : '.';
    }

    private static boolean guessHeader(List<String> lines, char delimiter, char quote) {
        if (lines.size() < 2 || delimiter == NO_DELIMITER) {
            return false;
        }
        List<String> h = split(lines.get(0), delimiter, quote);
        List<String> r = split(lines.get(1), delimiter, quote);
        int headerNumeric = 0;
        int rowNumeric = 0;
        for (String s : h) {
            if (looksNumeric(s)) {
                headerNumeric++;
            }
        }
        for (String s : r) {
            if (looksNumeric(s)) {
                rowNumeric++;
            }
        }
        // Una cabecera casi nunca tiene números; si la fila 2 tampoco, asumimos cabecera igualmente.
        return headerNumeric == 0 || headerNumeric < rowNumeric;
    }

    private static boolean looksNumeric(String s) {
        String t = s.trim().replace("\"", "");
        return !t.isEmpty() && t.matches("[-+]?[\\d.,]+([eE][-+]?\\d+)?");
    }
}
