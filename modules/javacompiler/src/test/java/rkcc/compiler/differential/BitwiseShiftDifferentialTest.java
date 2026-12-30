package rkcc.compiler.differential;

import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import rkcc.compiler.differential.DifferentialTestCase.OutputVar;

/**
 * Category F — Bitwise operators and Java JLS shift-distance masking boundaries for
 * {@code int} (& 31) and {@code long} (& 63).
 */
class BitwiseShiftDifferentialTest {

    static Stream<DifferentialTestCase> cases() {
        return Stream.of(
                DifferentialTestCase.standard(
                        "SHIFT-001",
                        """
                        int a = -1;
                        int b = 0x55AA_55AA;
                        int andR = a & b;
                        int orR = 0 | b;
                        int xorR = a ^ b;
                        int notR = ~b;
                        long la = -1L;
                        long lb = 0x1234_5678_9ABC_DEF0L;
                        long lNot = ~lb;
                        long lXor = la ^ lb;
                        """,
                        List.of(OutputVar.ofInt("andR"), OutputVar.ofInt("orR"),
                                OutputVar.ofInt("xorR"), OutputVar.ofInt("notR"),
                                OutputVar.ofLong("lNot"), OutputVar.ofLong("lXor"))),
                DifferentialTestCase.standard(
                        "SHIFT-002",
                        """
                        int x = 0x12345678;
                        int m1 = x << -1;
                        int d0 = x << 0;
                        int d1 = x << 1;
                        int d30 = x << 30;
                        int d31 = x << 31;
                        int d32 = x << 32;
                        int d33 = x << 33;
                        int d = 33;
                        int rt = x << d;
                        """,
                        List.of(OutputVar.ofInt("m1"), OutputVar.ofInt("d0"), OutputVar.ofInt("d1"),
                                OutputVar.ofInt("d30"), OutputVar.ofInt("d31"), OutputVar.ofInt("d32"),
                                OutputVar.ofInt("d33"), OutputVar.ofInt("rt"))),
                DifferentialTestCase.standard(
                        "SHIFT-003",
                        """
                        int neg = -2147483648;
                        int m1 = neg >> -1;
                        int d0 = neg >> 0;
                        int d1 = neg >> 1;
                        int d30 = neg >> 30;
                        int d31 = neg >> 31;
                        int d32 = neg >> 32;
                        int d33 = neg >> 33;
                        int d = 31;
                        int rt = neg >> d;
                        """,
                        List.of(OutputVar.ofInt("m1"), OutputVar.ofInt("d0"), OutputVar.ofInt("d1"),
                                OutputVar.ofInt("d30"), OutputVar.ofInt("d31"), OutputVar.ofInt("d32"),
                                OutputVar.ofInt("d33"), OutputVar.ofInt("rt"))),
                DifferentialTestCase.standard(
                        "SHIFT-004",
                        """
                        int neg = -1;
                        int m1 = neg >>> -1;
                        int d0 = neg >>> 0;
                        int d1 = neg >>> 1;
                        int d30 = neg >>> 30;
                        int d31 = neg >>> 31;
                        int d32 = neg >>> 32;
                        int d33 = neg >>> 33;
                        int d = -1;
                        int rt = neg >>> d;
                        """,
                        List.of(OutputVar.ofInt("m1"), OutputVar.ofInt("d0"), OutputVar.ofInt("d1"),
                                OutputVar.ofInt("d30"), OutputVar.ofInt("d31"), OutputVar.ofInt("d32"),
                                OutputVar.ofInt("d33"), OutputVar.ofInt("rt"))),
                DifferentialTestCase.standard(
                        "SHIFT-005",
                        """
                        long x = 1L;
                        long m1 = x << -1;
                        long d0 = x << 0;
                        long d1 = x << 1;
                        long d31 = x << 31;
                        long d32 = x << 32;
                        long d63 = x << 63;
                        long d64 = x << 64;
                        long d65 = x << 65;
                        int d = 65;
                        long rt = x << d;
                        """,
                        List.of(OutputVar.ofLong("m1"), OutputVar.ofLong("d0"), OutputVar.ofLong("d1"),
                                OutputVar.ofLong("d31"), OutputVar.ofLong("d32"), OutputVar.ofLong("d63"),
                                OutputVar.ofLong("d64"), OutputVar.ofLong("d65"), OutputVar.ofLong("rt"))),
                DifferentialTestCase.standard(
                        "SHIFT-006",
                        """
                        long lMin = -9223372036854775808L;
                        long sar32 = lMin >> 32;
                        long sar63 = lMin >> 63;
                        long sar64 = lMin >> 64;
                        long sar65 = lMin >> 65;
                        long usrM1 = lMin >>> -1;
                        long usr1 = lMin >>> 1;
                        long usr63 = lMin >>> 63;
                        long usr64 = lMin >>> 64;
                        long usr65 = lMin >>> 65;
                        """,
                        List.of(OutputVar.ofLong("sar32"), OutputVar.ofLong("sar63"), OutputVar.ofLong("sar64"),
                                OutputVar.ofLong("sar65"), OutputVar.ofLong("usrM1"), OutputVar.ofLong("usr1"),
                                OutputVar.ofLong("usr63"), OutputVar.ofLong("usr64"), OutputVar.ofLong("usr65"))),
                DifferentialTestCase.standard(
                        "SHIFT-007",
                        """
                        byte b = -1;
                        short s = -16;
                        char ch = 'A';
                        int bUrsh = b >>> 1;
                        int sRsh = s >> 2;
                        int cLsh = ch << 25;
                        """,
                        List.of(OutputVar.ofInt("bUrsh"), OutputVar.ofInt("sRsh"), OutputVar.ofInt("cLsh"))),
                DifferentialTestCase.standard(
                        "SHIFT-008",
                        """
                        int x = 1;
                        long longDist = 33L;
                        int maskedInt = x << longDist;
                        int maskedVar = x << 65L;
                        long lx = 1L;
                        byte byteDist = 63;
                        long lFromByte = lx << byteDist;
                        """,
                        List.of(OutputVar.ofInt("maskedInt"), OutputVar.ofInt("maskedVar"),
                                OutputVar.ofLong("lFromByte"))),
                DifferentialTestCase.standard(
                        "SHIFT-009",
                        """
                        int val = -1234567;
                        int packed = ((val & 0xFF) << 24) | ((val >>> 8) & 0xFF);
                        int negXor = (val ^ ~val) + 1;
                        """,
                        List.of(OutputVar.ofInt("packed"), OutputVar.ofInt("negXor"))));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    void verifiesBitwiseAndShiftsFourWay(DifferentialTestCase testCase, @TempDir Path tempDir) throws Exception {
        PhaseCTestSupport.verifySupportedCase("Category F: Bitwise and Shift Boundaries", testCase, tempDir);
    }
}
