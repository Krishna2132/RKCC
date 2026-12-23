package rkcc.benchmark;

import java.util.Map;

/**
 * Integration contract for Janesh's upcoming TAC/IR, optimization pass, and graph generation
 * metrics. Absent fields stay {@code null} until Janesh's compiler implementation emits them.
 */
public record JaneshIrTelemetryContract(
        boolean tacSupported,
        boolean graphSupported,
        Long tacNanos,
        Long dependencyGraphNanos,
        Long cfgNanos,
        Long callGraphNanos,
        Integer tacBeforeCount,
        Integer tacAfterCount,
        Integer tempCount,
        Integer graphNodeCount,
        Integer graphEdgeCount,
        String formattedTac) {

    public static JaneshIrTelemetryContract unavailable() {
        return new JaneshIrTelemetryContract(
                false, false, null, null, null, null, null, null, null, null, null, null);
    }

    public Long totalGraphNanos() {
        long sum = 0L;
        boolean any = false;
        if (dependencyGraphNanos != null) {
            sum += dependencyGraphNanos;
            any = true;
        }
        if (cfgNanos != null) {
            sum += cfgNanos;
            any = true;
        }
        if (callGraphNanos != null) {
            sum += callGraphNanos;
            any = true;
        }
        return any ? sum : null;
    }

    /**
     * Parses optional telemetry fields from compiler {@code --json} output without failing on legacy
     * compiler payloads that do not emit TAC or graph metrics yet.
     */
    @SuppressWarnings("unchecked")
    public static JaneshIrTelemetryContract fromCompilerJson(String json) {
        if (json == null || json.isBlank() || !json.trim().startsWith("{")) {
            return unavailable();
        }
        try {
            Object parsed = JsonReader.parse(json);
            if (!(parsed instanceof Map<?, ?> root)) {
                return unavailable();
            }
            Map<String, Object> metrics = asMap(root.get("metrics"));
            Map<String, Object> tac = asMap(root.get("tac"));
            Map<String, Object> graphs = asMap(root.get("graphs"));

            Long tacNs = msToNanos(asDouble(metrics, "tacMs"));
            Long depNs = msToNanos(asDouble(metrics, "dependencyGraphMs"));
            Long cfgNs = msToNanos(asDouble(metrics, "cfgMs"));
            Long callNs = msToNanos(asDouble(metrics, "callGraphMs"));
            if (depNs == null && cfgNs == null && callNs == null) {
                depNs = msToNanos(asDouble(metrics, "graphMs"));
            }

            Integer tacBefore = asInt(tac, "instructionCountBefore");
            if (tacBefore == null) {
                tacBefore = asInt(tac, "instructionCount");
            }
            Integer tacAfter = asInt(tac, "instructionCountAfter");
            Integer temps = asInt(tac, "tempCount");
            Integer gNodes = asInt(graphs, "nodeCount");
            Integer gEdges = asInt(graphs, "edgeCount");
            String tacText = tac != null && tac.get("formattedText") != null
                    ? String.valueOf(tac.get("formattedText"))
                    : null;

            boolean hasTac = tac != null || tacNs != null || tacBefore != null;
            boolean hasGraphs = graphs != null || depNs != null || cfgNs != null || callNs != null || gNodes != null;
            return new JaneshIrTelemetryContract(
                    hasTac, hasGraphs, tacNs, depNs, cfgNs, callNs,
                    tacBefore, tacAfter, temps, gNodes, gEdges, tacText);
        } catch (RuntimeException ex) {
            return unavailable();
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(Object obj) {
        return obj instanceof Map<?, ?> m ? (Map<String, Object>) m : null;
    }

    private static Double asDouble(Map<String, Object> map, String key) {
        if (map == null) {
            return null;
        }
        Object v = map.get(key);
        return v instanceof Number n ? n.doubleValue() : null;
    }

    private static Integer asInt(Map<String, Object> map, String key) {
        if (map == null) {
            return null;
        }
        Object v = map.get(key);
        return v instanceof Number n ? n.intValue() : null;
    }

    private static Long msToNanos(Double ms) {
        if (ms == null || !Double.isFinite(ms) || ms < 0.0) {
            return null;
        }
        return Math.round(ms * 1_000_000.0d);
    }
}
