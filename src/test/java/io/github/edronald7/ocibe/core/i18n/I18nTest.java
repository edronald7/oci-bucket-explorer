package io.github.edronald7.ocibe.core.i18n;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class I18nTest {

    @AfterEach
    void reset() {
        I18n.init(I18n.ES);
    }

    @Test
    void spanishIsTheBaseText() {
        I18n.init("es");
        assertEquals("Cargar más…", I18n.t("Cargar más…"));
    }

    @Test
    void englishTranslatesKeepingSpacesAndPlaceholders() {
        I18n.init("en");
        assertEquals("Load more…", I18n.t("Cargar más…"));
        assertEquals(" items · ", I18n.t(" elementos · "));
        assertEquals("Copy 3 objects", I18n.t("Copiar {0} objetos", 3));
        assertEquals("TREE", I18n.t("ÁRBOL"));
        assertEquals("texto sin traducción", I18n.t("texto sin traducción"));
        assertEquals("\nOS ", I18n.t("\nSO "));
    }

    @Test
    void emptySettingFollowsTheOperatingSystem() {
        assertEquals(java.util.Locale.getDefault().getLanguage().equals("es") ? "es" : "en", I18n.resolve(""));
        assertEquals("en", I18n.resolve("EN"));
    }

    @Test
    void propertiesFileLoadsWithoutBrokenEntries() throws Exception {
        Properties p = new Properties();
        p.load(new InputStreamReader(I18n.class.getResourceAsStream("/io/github/edronald7/ocibe/i18n/en.properties"), StandardCharsets.UTF_8));
        assertTrue(p.size() > 600, "traducciones: " + p.size());
        p.forEach((k, v) -> assertTrue(!v.toString().isBlank(), "valor vacío para «" + k + "»"));
    }
}
