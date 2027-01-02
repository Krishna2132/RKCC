package rkcc.benchmark;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class TestCatalogAndGeneratorTest {

    @Test
    void loadsExactFortyWorkbookCasesInOrder() {
        List<TestCaseDefinition> cases = new TestCatalogLoader().loadDefault();
        assertEquals(40, cases.size());
        for (int i = 0; i < 40; i++) {
            assertEquals(String.format("TC-%02d", i + 1), cases.get(i).id());
        }
        assertEquals(18, cases.stream().filter(t -> "Core".equals(t.category())).count());
        assertEquals(9, cases.stream().filter(t -> "Scale".equals(t.category())).count());
        assertEquals(13, cases.stream().filter(t -> "Extended".equals(t.category())).count());
        assertEquals(37, cases.stream().filter(TestCaseDefinition::benchmarkEligible).count());
        assertEquals(3, cases.stream().filter(t -> !t.benchmarkEligible()).count());
    }

    @Test
    void generatesDeterministicScaleProgramsOutsideTiming() {
        List<TestCaseDefinition> cases = new TestCatalogLoader().loadDefault();
        SourceProgramGenerator gen = new SourceProgramGenerator();

        GeneratedProgram tc15 = gen.generate(cases.get(14));
        assertEquals("TC-15", tc15.testId());
        assertEquals(101, tc15.statementCount());
        assertTrue(tc15.sourceCode().startsWith("int result = 0;"));

        GeneratedProgram tc31 = gen.generate(cases.get(30));
        assertEquals("TC-31", tc31.testId());
        assertTrue(tc31.sourceCode().contains("int x = 1;"));

        GeneratedProgram tc40Run1 = gen.generate(cases.get(39));
        GeneratedProgram tc40Run2 = gen.generate(cases.get(39));
        assertEquals(tc40Run1.sourceCode(), tc40Run2.sourceCode());
        assertEquals(100, tc40Run1.statementCount());
    }
}
