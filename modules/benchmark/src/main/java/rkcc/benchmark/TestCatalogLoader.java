package rkcc.benchmark;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Loads the permanent {@code TC-01}..{@code TC-40} benchmark test catalog from classpath JSON.
 */
public final class TestCatalogLoader {

    public static final String DEFAULT_RESOURCE = "/benchmark/test-catalog.json";

    public List<TestCaseDefinition> loadDefault() {
        try (InputStream in = TestCatalogLoader.class.getResourceAsStream(DEFAULT_RESOURCE)) {
            if (in == null) {
                throw new IllegalStateException("Missing resource: " + DEFAULT_RESOURCE);
            }
            return parseCatalog(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException ex) {
            throw new IllegalStateException("Failed reading catalog: " + DEFAULT_RESOURCE, ex);
        }
    }

    @SuppressWarnings("unchecked")
    public List<TestCaseDefinition> parseCatalog(String json) {
        Object rootObj = JsonReader.parse(json);
        if (!(rootObj instanceof Map<?, ?> root)) {
            throw new IllegalArgumentException("Catalog root must be a JSON object");
        }
        Object rawList = root.get("testCases");
        if (!(rawList instanceof List<?> items)) {
            throw new IllegalArgumentException("Catalog must contain 'testCases' array");
        }
        List<TestCaseDefinition> out = new ArrayList<>(items.size());
        for (Object item : items) {
            Map<String, Object> m = (Map<String, Object>) item;
            List<String> caps = new ArrayList<>();
            Object rawCaps = m.get("requiredCapabilities");
            if (rawCaps instanceof List<?> capList) {
                for (Object c : capList) {
                    caps.add(String.valueOf(c));
                }
            }
            out.add(new TestCaseDefinition(
                    asString(m.get("id")),
                    asString(m.get("name")),
                    asString(m.get("category")),
                    asString(m.get("priority")),
                    asString(m.get("sourceKind")),
                    asStringOrNull(m.get("generatorId")),
                    ((Number) m.get("statementScale")).intValue(),
                    asStringOrNull(m.get("sourceSnippet")),
                    asStringOrNull(m.get("expectedResultVar")),
                    asStringOrNull(m.get("expectedValue")),
                    asString(m.get("expectedOutcome")),
                    Boolean.TRUE.equals(m.get("nativeExecRequired")),
                    Boolean.TRUE.equals(m.get("benchmarkEligible")),
                    caps));
        }
        return List.copyOf(out);
    }

    private static String asString(Object o) {
        if (o == null) {
            throw new IllegalArgumentException("Missing required string field in catalog");
        }
        return String.valueOf(o);
    }

    private static String asStringOrNull(Object o) {
        return o == null ? null : String.valueOf(o);
    }
}
