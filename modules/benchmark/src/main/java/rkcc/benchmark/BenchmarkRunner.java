package rkcc.benchmark;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Executes warm-up and timed compiler benchmark runs, captures structural/timing records, checks
 * Java reference parity when requested, and records missing capabilities or toolchain blockers cleanly.
 */
public final class BenchmarkRunner {

    public record SuiteOutput(
            EnvironmentSnapshot environment,
            CapabilityStatus capabilities,
            List<BenchmarkRunRecord> runs,
            List<IssueRecord> issues,
            boolean cancelled) {
    }

    private final CompilerAdapter compilerAdapter;
    private final SourceProgramGenerator sourceGenerator;
    private final JavaReferenceRunner referenceRunner;
    private final NativeExecutorAdapter nativeExecutor;

    public BenchmarkRunner() {
        this(
                new InProcessJavaCompilerAdapter(),
                new SourceProgramGenerator(),
                new JavaReferenceRunner(),
                new NativeExecutorAdapter());
    }

    public BenchmarkRunner(
            CompilerAdapter compilerAdapter,
            SourceProgramGenerator sourceGenerator,
            JavaReferenceRunner referenceRunner,
            NativeExecutorAdapter nativeExecutor) {
        this.compilerAdapter = Objects.requireNonNull(compilerAdapter);
        this.sourceGenerator = Objects.requireNonNull(sourceGenerator);
        this.referenceRunner = Objects.requireNonNull(referenceRunner);
        this.nativeExecutor = Objects.requireNonNull(nativeExecutor);
    }

    public SuiteOutput run(
            List<TestCaseDefinition> testCases,
            BenchmarkSuiteConfig suiteConfig,
            EnvironmentSnapshot environment,
            CapabilityStatus capabilities,
            AtomicBoolean cancelFlag) {

        List<BenchmarkRunRecord> runs = new ArrayList<>();
        List<IssueRecord> issues = new ArrayList<>();
        int issueSeq = 1;
        boolean cancelled = false;
        boolean recordedTacBlocker = false;
        boolean recordedNativeBlocker = false;

        if (!capabilities.tacSupported() || !capabilities.graphSupported()) {
            recordedTacBlocker = true;
            issues.add(new IssueRecord(
                    String.format("ISS-%03d", issueSeq++),
                    "ALL",
                    "A/C",
                    "Blocked",
                    "TAC / Graph",
                    "TAC-dependent tests and graph metrics blocked pending IR and graph capability support",
                    "TAC, dependency graph, CFG, and call graph capabilities are not yet integrated in the compiler pipeline.",
                    "Blocked"));
        }

        if (!capabilities.accelerationSupported()) {
            issues.add(new IssueRecord(
                    String.format("ISS-%03d", issueSeq++),
                    "ALL",
                    "B/D",
                    "Blocked",
                    "Acceleration",
                    "Configs B and D unavailable pending compilation acceleration support",
                    "No compilation caching or incremental acceleration flags exist on upstream/main.",
                    "Blocked"));
        }

        for (TestCaseDefinition tc : testCases) {
            if (cancelFlag != null && cancelFlag.get()) {
                cancelled = true;
                break;
            }
            if (!capabilities.supportsCase(tc)) {
                issues.add(new IssueRecord(
                        String.format("ISS-%03d", issueSeq++),
                        tc.id(),
                        "ALL",
                        "Deferred",
                        "CapabilityCheck",
                        "Unsupported language subset in current JavaCompiler",
                        "Required capabilities " + tc.requiredCapabilities() + " are not yet implemented.",
                        "Deferred"));
                continue;
            }

            // Generate program OUTSIDE compiler measurement window.
            GeneratedProgram program = sourceGenerator.generate(tc);

            // Reference verification outside timed iterations.
            String refCheckSummary = "Not run";
            if (suiteConfig.verifyWithJavaReference() && !tc.expectsCompileRejection()
                    && (tc.expectedResultVar() != null || tc.expectsRuntimeFailure())) {
                JavaReferenceRunner.ReferenceOutcome ref = referenceRunner.evaluateVariable(
                        program.sourceCode(), tc.expectedResultVar());
                if (tc.expectsRuntimeFailure()) {
                    refCheckSummary = !ref.executed() ? "Ref trap confirmed: " + ref.errorMessage() : "Unexpected ref pass";
                } else if ("differential".equals(tc.expectedResultVar())) {
                    refCheckSummary = ref.executed()
                            ? "Java ref=" + ref.allVars().size() + "/" + tc.statementScale() + " verified"
                            : "Java ref error: " + ref.errorMessage();
                } else if (ref.executed() && tc.expectedValue().equals(ref.resultValue())) {
                    refCheckSummary = "Java ref=" + ref.resultValue();
                } else if (!ref.executed() && ref.errorMessage() != null && ref.errorMessage().contains("code too large")) {
                    refCheckSummary = "Java ref skipped (JVM 64KB method limit)";
                } else {
                    refCheckSummary = "Java ref mismatch: " + (ref.executed() ? ref.resultValue() : ref.errorMessage());
                }
            }

            for (BenchmarkConfigId cfg : suiteConfig.configs()) {
                if (cancelFlag != null && cancelFlag.get()) {
                    cancelled = true;
                    break;
                }
                if (!capabilities.isConfigAvailable(cfg)) {
                    runs.add(new BenchmarkRunRecord(
                            tc.id(),
                            cfg,
                            1,
                            "Timed",
                            suiteConfig.cachePolicy(),
                            environment.gitCommit(),
                            environment.environmentId(),
                            new TimingMetrics(null, null, null, null, null, null, null, null, null, null, null),
                            new StructuralMetrics(program.statementCount(), null, null, null, null, null, null, null, null),
                            capabilities.configNotes().get(cfg),
                            refCheckSummary,
                            "Unavailable"));
                    continue;
                }

                int totalRuns = suiteConfig.warmUpIterations() + suiteConfig.timedIterations();
                for (int r = 1; r <= totalRuns; r++) {
                    if (cancelFlag != null && cancelFlag.get()) {
                        cancelled = true;
                        break;
                    }
                    boolean isWarmup = r <= suiteConfig.warmUpIterations();
                    String phase = isWarmup ? "Warm-up" : "Timed";
                    int phaseRunNumber = isWarmup ? r : (r - suiteConfig.warmUpIterations());

                    CompilerAdapter.CompileExecutionResult compiled = compilerAdapter.compileTimed(program, cfg);

                    boolean matchesExpectation = tc.expectsCompileRejection() ? !compiled.success() : compiled.success();
                    String outcome = matchesExpectation ? "Pass" : "Fail";

                    if (suiteConfig.attemptNativeExecution() && compiled.success()
                            && !tc.expectsCompileRejection() && compiled.assemblyText() != null) {
                        NativeExecutorAdapter.NativeRunOutcome nativeOutcome =
                                nativeExecutor.executeIfAvailable(tc.id(), compiled.assemblyText());
                        if (!nativeOutcome.available() && !recordedNativeBlocker) {
                            recordedNativeBlocker = true;
                            issues.add(new IssueRecord(
                                    String.format("ISS-%03d", issueSeq++),
                                    tc.id(),
                                    cfg.name(),
                                    "Blocked",
                                    "NativeExec",
                                    "Linux x86-64 native execution unavailable on Windows host",
                                    nativeOutcome.message(),
                                    "Blocked"));
                        }
                    }

                    String resultOrError = compiled.success()
                            ? "Compiled NASM (" + compiled.assemblyText().length() + " chars); " + refCheckSummary
                            : (tc.expectsCompileRejection() ? "Expected compile rejection" : compiled.note());

                    String evidence = recordedTacBlocker
                            ? compiled.note() + " TAC/Graph blocked awaiting IR and graph capability integration."
                            : compiled.note();

                    runs.add(new BenchmarkRunRecord(
                            tc.id(),
                            cfg,
                            phaseRunNumber,
                            phase,
                            suiteConfig.cachePolicy(),
                            environment.gitCommit(),
                            environment.environmentId(),
                            compiled.timing(),
                            compiled.structure(),
                            resultOrError,
                            evidence,
                            outcome));
                }
            }
        }

        return new SuiteOutput(environment, capabilities, List.copyOf(runs), List.copyOf(issues), cancelled);
    }
}
