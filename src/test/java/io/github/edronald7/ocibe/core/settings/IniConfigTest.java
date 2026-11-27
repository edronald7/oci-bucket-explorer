package io.github.edronald7.ocibe.core.settings;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IniConfigTest {

    @TempDir
    Path dir;

    @Test
    void readsHandWrittenFile() throws Exception {
        Path ini = dir.resolve("config.ini");
        Files.writeString(ini, """
                # mis datos
                [DEFAULT]
                tenancy = ocid1.tenancy.oc1..aaaaten  ; el de la empresa
                region=sa-santiago-1
                regions = sa-santiago-1,  us-ashburn-1
                default_compartment = datalake-dev
                compartment.datalake-prod = ocid1.compartment.oc1..aaaprod
                compartment.datalake-dev = ocid1.compartment.oc1..aaadev

                [PROD-RO]
                namespace = minamespace
                """);
        Map<String, Settings.Connection> m = IniConfig.read(ini);
        Settings.Connection d = m.get("DEFAULT");
        assertEquals("ocid1.tenancy.oc1..aaaaten", d.tenancyId);
        assertEquals("sa-santiago-1", d.region);
        assertEquals(List.of("sa-santiago-1", "us-ashburn-1"), d.regions);
        assertEquals(2, d.compartments.size());
        assertEquals("datalake-prod", d.compartments.get(0).name);
        assertEquals("ocid1.compartment.oc1..aaadev", d.defaultCompartmentId);
        assertNull(d.namespace);
        assertEquals("minamespace", m.get("PROD-RO").namespace);
    }

    @Test
    void writePreservesCommentsAndUnknownKeys() throws Exception {
        Path ini = dir.resolve("config.ini");
        Files.writeString(ini, """
                # comentario del usuario
                [DEFAULT]
                # prod primero
                region = us-ashburn-1
                mi_clave = valor
                compartment.viejo = ocid1.compartment.oc1..old

                [OTRO]
                region = us-phoenix-1
                """);
        Map<String, Settings.Connection> m = IniConfig.read(ini);
        Settings.Connection d = m.get("DEFAULT");
        d.region = "sa-santiago-1";
        d.compartments.clear();
        d.compartments.add(new Settings.CompartmentRef("ocid1.compartment.oc1..new", "nuevo"));
        d.defaultCompartmentId = "ocid1.compartment.oc1..new";
        Settings.Connection n = new Settings.Connection();
        n.namespace = "ns2";
        m.put("NUEVO", n);
        IniConfig.write(ini, m);

        String text = Files.readString(ini);
        assertTrue(text.contains("# comentario del usuario"));
        assertTrue(text.contains("# prod primero"));
        assertTrue(text.contains("mi_clave = valor"));
        assertFalse(text.contains("compartment.viejo"));
        assertTrue(text.contains("default_compartment = nuevo"));
        assertTrue(text.contains("[NUEVO]\nnamespace = ns2"));

        Map<String, Settings.Connection> again = IniConfig.read(ini);
        assertEquals("sa-santiago-1", again.get("DEFAULT").region);
        assertEquals("ocid1.compartment.oc1..new", again.get("DEFAULT").defaultCompartmentId);
        assertEquals("us-phoenix-1", again.get("OTRO").region);
    }

    @Test
    void storeKeepsConnectionDataOutOfJsonAndMigratesLegacy() throws Exception {
        Path json = dir.resolve("settings.json");
        Files.writeString(json, """
                {"profile":"DEFAULT","regions":["sa-santiago-1"],"defaultRegion":"sa-santiago-1",
                 "compartments":[{"id":"ocid1.compartment.oc1..aaa","name":"prod"}],"defaultCompartmentId":"ocid1.compartment.oc1..aaa",
                 "threads":32}
                """);
        SettingsStore store = new SettingsStore(json);
        Settings s = store.load();
        assertEquals(32, s.threads);
        assertEquals("prod", s.current().compartments.get(0).name);
        assertEquals("sa-santiago-1", s.current().region);

        String savedJson = Files.readString(json);
        assertFalse(savedJson.contains("compartments"), savedJson);
        assertFalse(savedJson.contains("connections"), savedJson);
        String ini = Files.readString(store.iniFile());
        assertTrue(ini.contains("compartment.prod = ocid1.compartment.oc1..aaa"), ini);
        assertTrue(ini.startsWith("# OCI Bucket Explorer"), ini);

    }

    @Test
    void iniAloneCountsAsExistingConfig() throws Exception {
        Path json = dir.resolve("sub/settings.json");
        Files.createDirectories(json.getParent());
        Files.writeString(json.resolveSibling("config.ini"), "[DEFAULT]\ncompartment.prod = ocid1.compartment.oc1..aaa\n");
        assertTrue(new SettingsStore(json).exists());
        assertTrue(IniConfig.COMPARTMENT_OCID.matcher("ocid1.compartment.oc1..aaaaaaaabbbb").matches());
        assertFalse(IniConfig.COMPARTMENT_OCID.matcher("datalake-prod").matches());
        assertEquals("datalake-prod-1", IniConfig.sanitizeAlias(" datalake prod=1 "));
    }
}
