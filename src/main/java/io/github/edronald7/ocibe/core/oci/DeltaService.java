package io.github.edronald7.ocibe.core.oci;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.oracle.bmc.model.BmcException;
import com.oracle.bmc.objectstorage.model.ListObjects;
import com.oracle.bmc.objectstorage.model.ObjectSummary;
import com.oracle.bmc.objectstorage.requests.ListObjectsRequest;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lectura mínima del _delta_log: versión actual, último commit e historial. No lee los datos de la tabla.
 */
public final class DeltaService {

    public record Commit(long version, Instant timestamp, String operation, String user, String parameters) {
    }

    public record DeltaInfo(long version, Commit lastCommit) {
    }

    private static final Pattern COMMIT_FILE = Pattern.compile(".*/(\\d{20})\\.json$");
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final ObjectStorageService os;

    public DeltaService(ObjectStorageService os) {
        this.os = os;
    }

    /** Una sola petición (limit=1): ¿existe {@code prefix/_delta_log/}? */
    public boolean isDeltaTable(String region, String bucket, String folderPrefix) {
        return os.anyUnder(region, bucket, folderPrefix + "_delta_log/");
    }

    public DeltaInfo info(String region, String bucket, String folderPrefix) throws Exception {
        long v = latestVersion(region, bucket, folderPrefix);
        if (v < 0) {
            return new DeltaInfo(-1, null);
        }
        return new DeltaInfo(v, readCommit(region, bucket, folderPrefix, v));
    }

    public List<Commit> history(String region, String bucket, String folderPrefix, int max) throws Exception {
        long v = latestVersion(region, bucket, folderPrefix);
        List<Commit> out = new ArrayList<>();
        for (long i = v; i >= 0 && out.size() < max; i--) {
            Commit c = readCommit(region, bucket, folderPrefix, i);
            if (c == null) {
                break; // logs antiguos ya limpiados
            }
            out.add(c);
        }
        return out;
    }

    private long latestVersion(String region, String bucket, String folderPrefix) throws Exception {
        String log = folderPrefix + "_delta_log/";
        long fromCheckpoint = 0;
        try (InputStream in = os.open(region, bucket, log + "_last_checkpoint", null)) {
            JsonNode n = MAPPER.readTree(in);
            fromCheckpoint = n.path("version").asLong(0);
        } catch (BmcException e) {
            if (e.getStatusCode() != 404) {
                throw e;
            }
        }
        // Solo se listan los commits posteriores al checkpoint, así el coste es acotado.
        String start = log + String.format("%020d", fromCheckpoint);
        long max = -1;
        int pages = 0;
        do {
            ListObjects lo = os.session().os(region).listObjects(ListObjectsRequest.builder()
                    .namespaceName(os.namespace()).bucketName(bucket).prefix(log).start(start)
                    .limit(1000).fields("name").build()).getListObjects();
            for (ObjectSummary o : lo.getObjects()) {
                Matcher m = COMMIT_FILE.matcher(o.getName());
                if (m.matches()) {
                    max = Math.max(max, Long.parseLong(m.group(1)));
                }
            }
            start = lo.getNextStartWith();
        } while (start != null && ++pages < 20);
        return max;
    }

    private Commit readCommit(String region, String bucket, String folderPrefix, long version) throws Exception {
        String key = folderPrefix + "_delta_log/" + String.format("%020d", version) + ".json";
        try (BufferedReader r = new BufferedReader(new InputStreamReader(os.open(region, bucket, key, null), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                if (!line.contains("\"commitInfo\"")) {
                    continue;
                }
                JsonNode ci = MAPPER.readTree(line).path("commitInfo");
                Instant ts = ci.has("timestamp") ? Instant.ofEpochMilli(ci.get("timestamp").asLong()) : null;
                String user = ci.path("userName").asText(ci.path("engineInfo").asText(""));
                JsonNode params = ci.path("operationParameters");
                return new Commit(version, ts, ci.path("operation").asText("?"), user,
                        params.isMissingNode() ? "" : params.toString());
            }
            return new Commit(version, null, "?", "", "");
        } catch (BmcException e) {
            if (e.getStatusCode() == 404) {
                return null;
            }
            throw e;
        }
    }
}
