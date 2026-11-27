package io.github.edronald7.ocibe.core.oci;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AuthDiagnosticsTest {

    @TempDir
    Path dir;

    @Test
    void fingerprintMatchesOciFormatIncludingConsoleTrailer() throws Exception {
        KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
        g.initialize(2048);
        KeyPair kp = g.generateKeyPair();
        String pem = "-----BEGIN PRIVATE KEY-----\n"
                + Base64.getMimeEncoder(64, "\n".getBytes()).encodeToString(kp.getPrivate().getEncoded())
                + "\n-----END PRIVATE KEY-----\nOCI_API_KEY\n";
        String expected = HexFormat.ofDelimiter(":").formatHex(MessageDigest.getInstance("MD5").digest(kp.getPublic().getEncoded()));
        assertEquals(expected, AuthDiagnostics.fingerprintOf(pem));

        Path key = dir.resolve("k.pem");
        Files.writeString(key, pem);
        Path cfg = dir.resolve("config");
        Files.writeString(cfg, "[DEFAULT]\nuser=ocid1.user.oc1..aaaauser1\nfingerprint=" + expected
                + "\nkey_file=" + key + "\ntenancy=ocid1.tenancy.oc1..aaaaten1\nregion=us-ashburn-1\n");
        List<AuthDiagnostics.Check> checks = AuthDiagnostics.run(cfg.toString(), "DEFAULT", null);
        assertTrue(checks.stream().allMatch(c -> c.status() == AuthDiagnostics.Status.OK), checks.toString());

        List<AuthDiagnostics.Check> bad = AuthDiagnostics.run(cfg.toString(), "DEFAULT", "no-es-un-ocid");
        assertTrue(bad.stream().anyMatch(c -> c.status() == AuthDiagnostics.Status.FAIL));
    }
}
