package rkcc.benchmark;

/**
 * Compilation cache policy for a benchmark measurement.
 */
public enum CachePolicy {
    DISABLED("disabled"),
    MISS("miss"),
    HIT("hit");

    private final String cliValue;

    CachePolicy(String cliValue) {
        this.cliValue = cliValue;
    }

    public String cliValue() {
        return cliValue;
    }
}
