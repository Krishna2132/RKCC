package rkcc.benchmark;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;
import rkcc.compiler.ir.OptimizationLevel;

class ReconciledBenchmarkRegressionTest {

    private static final String SAMPLE_PROGRAM = """
            int a = 10;
            int b = 20;
            int c = a + b * 2;
            """;

    @Test
    void configMatrixPreservesLegacyAndFourWayMappings() {
        assertEquals(BackendType.DEFAULT, BenchmarkConfigId.A.backendType());
        assertEquals(OptimizationLevel.NONE, BenchmarkConfigId.A.optimizationLevel());
        assertEquals(CachePolicy.DISABLED, BenchmarkConfigId.A.defaultCachePolicy());

        assertEquals(CachePolicy.HIT, BenchmarkConfigId.B.defaultCachePolicy());
        assertEquals(OptimizationLevel.STANDARD, BenchmarkConfigId.C.optimizationLevel());
        assertEquals(CachePolicy.HIT, BenchmarkConfigId.D.defaultCachePolicy());
        assertEquals(OptimizationLevel.STANDARD, BenchmarkConfigId.D.optimizationLevel());

        assertEquals(BackendType.DEFAULT, BenchmarkConfigId.DEFAULT_O0.backendType());
        assertEquals(BackendType.DEFAULT, BenchmarkConfigId.DEFAULT_O1.backendType());
        assertEquals(BackendType.TAC, BenchmarkConfigId.TAC_O0.backendType());
        assertEquals(BackendType.TAC, BenchmarkConfigId.TAC_O1.backendType());
        assertFalse(BenchmarkConfigId.DEFAULT_O0.useTacBackend());
        assertTrue(BenchmarkConfigId.TAC_O0.useTacBackend());
    }

    @Test
    void inProcessAdapterRespectsBackendAndCacheIsolation() {
        InProcessJavaCompilerAdapter adapter = new InProcessJavaCompilerAdapter();
        GeneratedProgram program = new GeneratedProgram("TC-REG", "BenchSample.java", SAMPLE_PROGRAM, 5, 0L);

        CompilerAdapter.CompileExecutionResult defO0 = adapter.compileTimed(program, BenchmarkConfigId.DEFAULT_O0, CachePolicy.DISABLED);
        assertTrue(defO0.success(), () -> "DEFAULT_O0 failed: " + defO0.note());
        assertNotNull(defO0.assemblyText());
        assertNotNull(defO0.timing().compileTotalNanos());
        assertTrue(defO0.timing().compileTotalNanos() > 0);

        CompilerAdapter.CompileExecutionResult tacO1 = adapter.compileTimed(program, BenchmarkConfigId.TAC_O1, CachePolicy.DISABLED);
        assertTrue(tacO1.success(), () -> "TAC_O1 failed: " + tacO1.note());
        assertNotNull(tacO1.assemblyText());
        assertNotNull(tacO1.structure().tacBeforeCount());
        assertTrue(tacO1.structure().tacBeforeCount() > 0);

        CompilerAdapter.CompileExecutionResult cacheHit = adapter.compileTimed(program, BenchmarkConfigId.TAC_O1, CachePolicy.HIT);
        assertTrue(cacheHit.success());
        assertNull(cacheHit.timing().lexerNanos(), "Cache HIT must not report lexer stage timing");
        assertNull(cacheHit.timing().codegenNanos(), "Cache HIT must not report codegen stage timing");
        assertNotNull(cacheHit.timing().compileTotalNanos());
    }

    @Test
    void testCatalogContainsAllFortyCases() throws Exception {
        List<TestCaseDefinition> cases = new TestCatalogLoader().loadDefault();
        assertEquals(40, cases.size());
        assertEquals("TC-01", cases.get(0).id());
        assertEquals("TC-40", cases.get(39).id());
    }
}
