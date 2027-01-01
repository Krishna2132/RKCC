package rkcc.benchmark;

import com.sun.management.OperatingSystemMXBean;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import rkcc.compiler.codegen.NativeToolchainDetector;
import rkcc.compiler.codegen.ToolchainAvailability;

/**
 * Captures verified host hardware, OS, JVM, toolchain, and Git revision details.
 */
public final class EnvironmentDetector {

    public EnvironmentSnapshot detect(Path repositoryRoot, String cachePolicy) {
        String osName = System.getProperty("os.name", "unknown");
        String osVersion = System.getProperty("os.version", "unknown");
        String osArch = System.getProperty("os.arch", "unknown");
        int cores = Runtime.getRuntime().availableProcessors();
        Long totalRam = readTotalPhysicalMemoryBytes();
        String cpuModel = detectCpuModel(osName);

        String javaVersion = System.getProperty("java.version", "unknown");
        String jvmName = System.getProperty("java.vm.name", "unknown");
        String jvmInfo = System.getProperty("java.vm.info", "unknown");

        String mavenVersion = probeFirstLine(List.of("cmd", "/c", "mvn", "-version"), osName)
                .orElse(null);

        ToolchainAvailability nativeTools = new NativeToolchainDetector().detect();
        String nasmVer = nativeTools.nasmVersion().orElse(null);
        String ldVer = nativeTools.linkerVersion().orElse(null);
        String gccVer = nativeTools.gccVersion().orElse(null);
        String wslStatus = nativeTools.available()
                ? nativeTools.mode().name()
                : nativeTools.summary();

        String branch = runGit(repositoryRoot, "rev-parse", "--abbrev-ref", "HEAD").orElse("unknown");
        String commit = runGit(repositoryRoot, "rev-parse", "--short", "HEAD").orElse("unknown");

        String envId = sanitizeId(osName) + "-" + sanitizeId(osArch) + "-jdk" + sanitizeId(javaVersion);
        return new EnvironmentSnapshot(
                envId,
                Instant.now().toString(),
                osName,
                osVersion,
                osArch,
                cpuModel,
                cores,
                totalRam,
                javaVersion,
                jvmName,
                jvmInfo,
                mavenVersion,
                nasmVer,
                ldVer,
                gccVer,
                wslStatus,
                nativeTools.available(),
                branch,
                commit,
                cachePolicy == null || cachePolicy.isBlank() ? "Cold" : cachePolicy);
    }

    private static Long readTotalPhysicalMemoryBytes() {
        var bean = ManagementFactory.getOperatingSystemMXBean();
        if (bean instanceof OperatingSystemMXBean sunBean) {
            long total = sunBean.getTotalMemorySize();
            return total > 0 ? total : null;
        }
        return null;
    }

    private static String detectCpuModel(String osName) {
        if (osName.toLowerCase(Locale.ROOT).contains("win")) {
            Optional<String> regOut = runCommand(List.of(
                    "reg", "query", "HKLM\\HARDWARE\\DESCRIPTION\\System\\CentralProcessor\\0",
                    "/v", "ProcessorNameString"));
            if (regOut.isPresent()) {
                for (String line : regOut.get().lines().toList()) {
                    if (line.contains("ProcessorNameString")) {
                        String[] parts = line.split("REG_SZ", 2);
                        if (parts.length == 2 && !parts[1].isBlank()) {
                            return parts[1].trim();
                        }
                    }
                }
            }
            String id = System.getenv("PROCESSOR_IDENTIFIER");
            return id != null && !id.isBlank() ? id : "unknown";
        }
        return runCommand(List.of("sh", "-c", "lscpu | grep -m1 'Model name' | cut -d: -f2"))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .orElse("unknown");
    }

    private static Optional<String> probeFirstLine(List<String> command, String osName) {
        List<String> effective = osName.toLowerCase(Locale.ROOT).contains("win")
                ? command
                : command.subList(2, command.size());
        return runCommand(effective).map(s -> s.lines().findFirst().orElse("").trim()).filter(s -> !s.isEmpty());
    }

    private static Optional<String> runGit(Path repoRoot, String... args) {
        if (repoRoot == null) {
            return Optional.empty();
        }
        List<String> cmd = new java.util.ArrayList<>();
        cmd.add("git");
        cmd.add("-C");
        cmd.add(repoRoot.toString());
        cmd.addAll(List.of(args));
        return runCommand(cmd).map(String::trim).filter(s -> !s.isEmpty());
    }

    private static Optional<String> runCommand(List<String> command) {
        try {
            Process p = new ProcessBuilder(command).redirectErrorStream(true).start();
            if (!p.waitFor(5, TimeUnit.SECONDS)) {
                p.destroyForcibly();
                return Optional.empty();
            }
            if (p.exitValue() != 0) {
                return Optional.empty();
            }
            return Optional.of(new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException | InterruptedException ex) {
            if (ex instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            return Optional.empty();
        }
    }

    private static String sanitizeId(String raw) {
        return raw.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9._-]+", "-").replaceAll("(^-|-$)", "");
    }
}
