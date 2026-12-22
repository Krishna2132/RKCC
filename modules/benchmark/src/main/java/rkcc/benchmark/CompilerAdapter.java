package rkcc.benchmark;

import java.util.List;
import rkcc.compiler.diagnostics.Diagnostic;
import rkcc.compiler.integration.CompilationStage;

/**
 * Boundary separating benchmark runners from concrete compiler pipeline invocation strategies.
 */
public interface CompilerAdapter {

    record CompileExecutionResult(
            boolean success,
            CompilationStage failedStage,
            String assemblyText,
            String tacText,
            List<Diagnostic> diagnostics,
            TimingMetrics timing,
            StructuralMetrics structure,
            String note) {
    }

    CompileExecutionResult compileTimed(GeneratedProgram program, BenchmarkConfigId config);
}
