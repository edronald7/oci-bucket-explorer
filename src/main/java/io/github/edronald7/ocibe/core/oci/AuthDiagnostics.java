package io.github.edronald7.ocibe.core.oci;

import io.github.edronald7.ocibe.core.i18n.I18n;
import com.oracle.bmc.ConfigFileReader;

import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.RSAPublicKeySpec;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Comprobaciones locales del perfil cuando OCI responde 401. No llama a la red ni muestra la clave:
 * solo dice qué está bien y qué no, para acotar la causa.
 */
public final class AuthDiagnostics {

    public enum Status { OK, FAIL, UNKNOWN }

    public record Check(Status status, String text) {
    }

    private static final Pattern OCID_TENANCY = Pattern.compile("^ocid1\\.tenancy\\.[a-z0-9-]+\\.[a-z0-9-]*\\.[a-z0-9]+$");
    private static final Pattern OCID_USER = Pattern.compile("^ocid1\\.user\\.[a-z0-9-]+\\.[a-z0-9-]*\\.[a-z0-9]+$");

    private AuthDiagnostics() {
    }

    public static List<Check> run(String configPath, String profile, String tenancyOverride) {
        List<Check> out = new ArrayList<>();
        ConfigFileReader.ConfigFile cfg;
        try {
            cfg = ConfigFileReader.parse(OciSession.expand(configPath), profile);
            out.add(new Check(Status.OK, I18n.t("El perfil ") + profile + I18n.t(" se lee correctamente")));
        } catch (Exception e) {
            out.add(new Check(Status.FAIL, I18n.t("No se pudo leer el perfil ") + profile + ": " + e.getMessage()));
            return out;
        }

        String tenancy = tenancyOverride == null || tenancyOverride.isBlank() ? cfg.get("tenancy") : tenancyOverride.trim();
        out.add(tenancy != null && OCID_TENANCY.matcher(tenancy).matches()
                ? new Check(Status.OK, I18n.t("El OCID del tenancy tiene un formato válido"))
                : new Check(Status.FAIL, I18n.t("El OCID del tenancy no tiene el formato ocid1.tenancy.oc1..xxxx")));
        String user = cfg.get("user");
        out.add(user != null && OCID_USER.matcher(user).matches()
                ? new Check(Status.OK, I18n.t("El OCID del usuario tiene un formato válido"))
                : new Check(Status.FAIL, I18n.t("El OCID del usuario no tiene el formato ocid1.user.oc1..xxxx")));

        String keyFile = cfg.get("key_file");
        if (keyFile == null) {
            out.add(new Check(Status.FAIL, I18n.t("El perfil no define key_file")));
            return out;
        }
        Path key = Path.of(OciSession.expand(keyFile));
        if (!Files.isReadable(key)) {
            out.add(new Check(Status.FAIL, I18n.t("No se encuentra o no se puede leer la clave privada: ") + key));
            return out;
        }
        out.add(new Check(Status.OK, I18n.t("La clave privada existe y se puede leer")));

        try {
            String fp = fingerprintOf(Files.readString(key));
            if (fp == null) {
                out.add(new Check(Status.UNKNOWN, I18n.t("No se pudo verificar el fingerprint (clave cifrada o en formato PKCS#1)")));
            } else if (fp.equalsIgnoreCase(cfg.get("fingerprint") == null ? "" : cfg.get("fingerprint").trim())) {
                out.add(new Check(Status.OK, I18n.t("El fingerprint del perfil corresponde a la clave privada")));
            } else {
                out.add(new Check(Status.FAIL, I18n.t("El fingerprint del perfil NO corresponde a la clave privada (la clave es ") + fp + ")"));
            }
        } catch (Exception e) {
            out.add(new Check(Status.UNKNOWN, I18n.t("No se pudo verificar el fingerprint: ") + e.getMessage()));
        }
        return out;
    }

    /** Fingerprint OCI (MD5 de la clave pública DER) a partir de una clave privada PKCS#8 sin cifrar; null si no aplica. */
    static String fingerprintOf(String pem) throws Exception {
        if (!pem.contains("-----BEGIN PRIVATE KEY-----")) {
            return null;
        }
        // Solo el bloque entre BEGIN y END: las claves de la consola de OCI traen una línea "OCI_API_KEY" al final.
        int a = pem.indexOf("-----BEGIN PRIVATE KEY-----") + "-----BEGIN PRIVATE KEY-----".length();
        int b = pem.indexOf("-----END PRIVATE KEY-----", a);
        String b64 = pem.substring(a, b < 0 ? pem.length() : b).replaceAll("\\s", "");
        KeyFactory kf = KeyFactory.getInstance("RSA");
        RSAPrivateCrtKey priv = (RSAPrivateCrtKey) kf.generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(b64)));
        BigInteger mod = priv.getModulus();
        byte[] der = kf.generatePublic(new RSAPublicKeySpec(mod, priv.getPublicExponent())).getEncoded();
        byte[] md5 = MessageDigest.getInstance("MD5").digest(der);
        return HexFormat.ofDelimiter(":").formatHex(md5);
    }
}
