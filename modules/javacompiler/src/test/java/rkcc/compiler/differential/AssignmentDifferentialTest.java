package rkcc.compiler.differential;

import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import rkcc.compiler.differential.DifferentialTestCase.OutputVar;

/**
 * Category G — Variable declarations, reassignments, dependency chains, and stale
 * constant propagation boundaries.
 */
class AssignmentDifferentialTest {

    static Stream<DifferentialTestCase> cases() {
        return Stream.of(
                DifferentialTestCase.standard(
                        "ASSIGN-001",
                        """
                        int a;
                        byte b;
                        long l;
                        a = 42;
                        b = (byte) (a + 100);
                        l = a * 100000000L;
                        """,
                        List.of(OutputVar.ofInt("a"), OutputVar.ofByte("b"), OutputVar.ofLong("l"))),
                DifferentialTestCase.standard(
                        "ASSIGN-002",
                        """
                        int a = 10;
                        int b = a + 5;
                        a = 25;
                        int c = a + 5;
                        int sum = b + c;
                        """,
                        List.of(OutputVar.ofInt("a"), OutputVar.ofInt("b"),
                                OutputVar.ofInt("c"), OutputVar.ofInt("sum"))),
                DifferentialTestCase.standard(
                        "ASSIGN-003",
                        """
                        int x = 3;
                        x = x + 4;
                        x = x * x;
                        x = x - 10;
                        """,
                        List.of(OutputVar.ofInt("x"))),
                DifferentialTestCase.standard(
                        "ASSIGN-004",
                        """
                        int x = 11;
                        int y = -29;
                        int tmp = x;
                        x = y;
                        y = tmp;
                        int check = x - y;
                        """,
                        List.of(OutputVar.ofInt("x"), OutputVar.ofInt("y"),
                                OutputVar.ofInt("tmp"), OutputVar.ofInt("check"))),
                DifferentialTestCase.trapping(
                        "ASSIGN-005",
                        """
                        int dead = 10;
                        dead = 20;
                        int z = 0;
                        int live = 5;
                        live = 100 / z;
                        """,
                        List.of(OutputVar.ofInt("dead"), OutputVar.ofInt("z"), OutputVar.ofInt("live"))),
                DifferentialTestCase.standard(
                        "ASSIGN-006",
                        """
                        byte b = 100;
                        int acc = b + b;
                        b = (byte) (b + 30);
                        acc = acc + b;
                        """,
                        List.of(OutputVar.ofByte("b"), OutputVar.ofInt("acc"))),
                DifferentialTestCase.rawBits(
                        "ASSIGN-007",
                        """
                        double x = -0.0;
                        double first = x;
                        x = 0.0;
                        double sum = x + first;
                        """,
                        List.of(OutputVar.ofDouble("first"), OutputVar.ofDouble("x"), OutputVar.ofDouble("sum"))),
                DifferentialTestCase.standard(
                        "ASSIGN-008",
                        """
                        int a = 1;
                        int b = a + a + a;
                        a = b + 2;
                        int c = a * 2 - b;
                        a = c + b - a;
                        """,
                        List.of(OutputVar.ofInt("a"), OutputVar.ofInt("b"), OutputVar.ofInt("c"))));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    void verifiesAssignmentsAndDependenciesFourWay(DifferentialTestCase testCase, @TempDir Path tempDir)
            throws Exception {
        PhaseCTestSupport.verifySupportedCase("Category G: Assignments and Dependencies", testCase, tempDir);
    }
}
