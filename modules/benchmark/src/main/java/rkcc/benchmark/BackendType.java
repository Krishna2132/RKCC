package rkcc.benchmark;

/**
 * Compiler code generation backend under test.
 */
public enum BackendType {
    DEFAULT("default", false),
    TAC("tac", true);

    private final String cliValue;
    private final boolean useTacBackend;

    BackendType(String cliValue, boolean useTacBackend) {
        this.cliValue = cliValue;
        this.useTacBackend = useTacBackend;
    }

    public String cliValue() {
        return cliValue;
    }

    public boolean useTacBackend() {
        return useTacBackend;
    }
}
