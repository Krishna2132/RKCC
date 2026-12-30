package rkcc.studio.compiler.acceleration;

import java.nio.file.Path;

/**
 * Capability-gated compiler acceleration configuration controlling in-process caching,
 * cache-bypass recompilation, stage profiling, and Linux-only opt-in native binary caching.
 */
public record AccelerationConfiguration(
    boolean enabled,
    boolean cachingEnabled,
    boolean incrementalEnabled,
    boolean parallelEnabled,
    int workerCount,
    Path cacheDirectory,
    boolean stageProfilingEnabled,
    boolean bypassCache,
    boolean nativeBuildCacheEnabled
) {

    public AccelerationConfiguration(
        boolean enabled,
        boolean cachingEnabled,
        boolean incrementalEnabled,
        boolean parallelEnabled,
        int workerCount,
        Path cacheDirectory,
        boolean stageProfilingEnabled
    ) {
        this(
            enabled,
            cachingEnabled,
            incrementalEnabled,
            parallelEnabled,
            workerCount,
            cacheDirectory,
            stageProfilingEnabled,
            false,
            false
        );
    }

    public AccelerationConfiguration {
        if (workerCount < 0) {
            workerCount = 0;
        }
        cacheDirectory = cacheDirectory != null ? cacheDirectory.toAbsolutePath().normalize() : null;
    }

    public static AccelerationConfiguration defaultInProcess() {
        return new AccelerationConfiguration(true, true, false, false, 0, null, true, false, false);
    }

    public static AccelerationConfiguration disabled() {
        return new AccelerationConfiguration(false, false, false, false, 0, null, false, false, false);
    }

    public AccelerationConfiguration withBypassCache(boolean nextBypassCache) {
        return new AccelerationConfiguration(
            enabled, cachingEnabled, incrementalEnabled, parallelEnabled, workerCount,
            cacheDirectory, stageProfilingEnabled, nextBypassCache, nativeBuildCacheEnabled
        );
    }

    public AccelerationConfiguration withCachingEnabled(boolean nextCachingEnabled) {
        return new AccelerationConfiguration(
            enabled || nextCachingEnabled,
            nextCachingEnabled,
            incrementalEnabled,
            parallelEnabled,
            workerCount,
            cacheDirectory,
            stageProfilingEnabled,
            bypassCache,
            nativeBuildCacheEnabled
        );
    }

    public AccelerationConfiguration withNativeBuildCacheEnabled(boolean nextNativeCacheEnabled) {
        return new AccelerationConfiguration(
            enabled, cachingEnabled, incrementalEnabled, parallelEnabled, workerCount,
            cacheDirectory, stageProfilingEnabled, bypassCache, nextNativeCacheEnabled
        );
    }
}
