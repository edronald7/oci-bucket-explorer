package io.github.edronald7.ocibe.core.i18n;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Properties;

/**
 * Idioma de la interfaz. El texto base es el español (el que aparece en el código): {@link #t(String)} devuelve la
 * traducción de i18n/en.properties cuando el idioma es inglés, o el mismo texto si no hay traducción.
 * El idioma se fija al arrancar (o al cambiarlo en el asistente); en el resto de la app se aplica al reiniciar.
 */
public final class I18n {

    public static final String ES = "es";
    public static final String EN = "en";

    private static volatile String lang = ES;
    private static volatile Properties en;

    private I18n() {
    }

    /** @param setting "es", "en" o vacío/null = según el idioma del sistema operativo (español si es español, si no inglés) */
    public static void init(String setting) {
        lang = resolve(setting);
    }

    public static String resolve(String setting) {
        if (ES.equalsIgnoreCase(setting) || EN.equalsIgnoreCase(setting)) {
            return setting.toLowerCase(Locale.ROOT);
        }
        return ES.equals(Locale.getDefault().getLanguage()) ? ES : EN;
    }

    public static String lang() {
        return lang;
    }

    public static boolean isEnglish() {
        return EN.equals(lang);
    }

    /** Locale para números y fechas. */
    public static Locale locale() {
        return isEnglish() ? Locale.US : Locale.forLanguageTag("es-ES");
    }

    /** Traduce un texto escrito en español. */
    public static String t(String es) {
        if (es == null || !isEnglish()) {
            return es;
        }
        String v = english().getProperty(es);
        return v == null ? es : v;
    }

    /** Traduce y sustituye {0}, {1}… por los argumentos. */
    public static String t(String es, Object... args) {
        String s = t(es);
        for (int i = 0; i < args.length; i++) {
            s = s.replace("{" + i + "}", String.valueOf(args[i]));
        }
        return s;
    }

    private static Properties english() {
        if (en == null) {
            synchronized (I18n.class) {
                if (en == null) {
                    Properties p = new Properties();
                    try (InputStream in = I18n.class.getResourceAsStream("/io/github/edronald7/ocibe/i18n/en.properties")) {
                        if (in != null) {
                            p.load(new InputStreamReader(in, StandardCharsets.UTF_8));
                        }
                    } catch (IOException ignored) {
                        // sin traducciones: se muestra el español
                    }
                    en = p;
                }
            }
        }
        return en;
    }
}
