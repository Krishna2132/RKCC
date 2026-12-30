package rkcc.compiler.cache;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import rkcc.compiler.integration.CompilationRequest;
import rkcc.compiler.ir.OptimizationLevel;

class CacheKeyTest {

    private static CompilationRequest request(String name, String code, boolean asm, String target) {
        return new CompilationRequest(name, code, asm, target);
    }

    @Test
    void keyIsA64CharLowercaseHexSha256() {
        String hex = CacheKey.of(CompilationRequest.of("a.java", "int a = 1;")).hex();
        assertEquals(64, hex.length());
        assertTrue(hex.matches("[0-9a-f]{64}"), hex);
    }

    @Test
    void sameInputsGiveEqualKeys() {
        CacheKey a = CacheKey.of(request("a.java", "int a = 1;", true, "x86_64-nasm-proposed"));
        CacheKey b = CacheKey.of(request("a.java", "int a = 1;", true, "x86_64-nasm-proposed"));
        assertEquals(a, b);
        assertEquals(a.hashCode(), b.hashCode());
    }

    @Test
    void everyInputThatCanChangeTheOutputChangesTheKey() {
        CacheKey base = CacheKey.of(request("a.java", "int a = 1;", true, "x86_64-nasm-proposed"));
        assertNotEquals(base, CacheKey.of(request("b.java", "int a = 1;", true, "x86_64-nasm-proposed")), "source name");
        assertNotEquals(base, CacheKey.of(request("a.java", "int a = 2;", true, "x86_64-nasm-proposed")), "source code");
        assertNotEquals(base, CacheKey.of(request("a.java", "int a = 1;", false, "x86_64-nasm-proposed")), "generateAssembly");
        assertNotEquals(base, CacheKey.of(request("a.java", "int a = 1;", true, "other-target")), "target architecture");
        assertNotEquals(base, CacheKey.of(request("a.java", "int a = 1; ", true, "x86_64-nasm-proposed")), "trailing space");
    }

    @Test
    void fieldBoundariesCannotBeShifted() {
        // ("ab","c") must not collide with ("a","bc"): each field is length-prefixed before hashing
        assertNotEquals(CacheKey.ofParts("ab", "c"), CacheKey.ofParts("a", "bc"));
        assertNotEquals(CacheKey.of(request("ab", "c", true, "t")), CacheKey.of(request("a", "bc", true, "t")));
        assertNotEquals(CacheKey.ofParts("a", ""), CacheKey.ofParts("", "a"));
    }

    @Test
    void unicodeAndLargeSourcesAreHashedWithoutLoss() {
        String big = "int x = 1; // \u00e9\u4e2d\u6587\n".repeat(50_000);
        CacheKey a = CacheKey.of(CompilationRequest.of("big", big));
        CacheKey b = CacheKey.of(CompilationRequest.of("big", big + " "));
        assertNotEquals(a, b);
        assertEquals(a, CacheKey.of(CompilationRequest.of("big", big)));
    }

    @Test
    void fourWayBackendAndOptimizationConfigurationsHaveDistinctCacheKeys() {
        String source = "int a = 2 + 3; int b = a * 4;";
        String target = CompilationRequest.of("calc.java", source).targetArchitecture();
        CacheKey defaultO0 = CacheKey.of(new CompilationRequest("calc.java", source, true, target, OptimizationLevel.NONE, false));
        CacheKey defaultO1 = CacheKey.of(new CompilationRequest("calc.java", source, true, target, OptimizationLevel.STANDARD, false));
        CacheKey tacO0 = CacheKey.of(new CompilationRequest("calc.java", source, true, target, OptimizationLevel.NONE, true));
        CacheKey tacO1 = CacheKey.of(new CompilationRequest("calc.java", source, true, target, OptimizationLevel.STANDARD, true));

        assertEquals(4, java.util.Set.of(defaultO0, defaultO1, tacO0, tacO1).size(),
                "DEFAULT_O0, DEFAULT_O1, TAC_O0, and TAC_O1 must produce 4 distinct CacheKeys");
    }

    @Test
    void toStringDoesNotDumpTheWholeHash() {
        assertTrue(CacheKey.of(CompilationRequest.of("a", "int a = 1;")).toString().length() < 40);
    }
}
