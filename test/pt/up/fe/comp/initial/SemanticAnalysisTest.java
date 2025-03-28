package pt.up.fe.comp.initial;

import org.junit.Test;
import pt.up.fe.comp.TestUtils;
import pt.up.fe.comp.jmm.analysis.JmmSemanticsResult;
import pt.up.fe.comp.jmm.report.Report;
import pt.up.fe.comp.jmm.report.ReportType;
import pt.up.fe.specs.util.SpecsIo;

import java.util.List;

import static org.junit.Assert.*;

public class SemanticAnalysisTest {

    // Helper method to load and analyze a test file
    private JmmSemanticsResult analyzeTestFile(String filename) {
        return TestUtils.analyse(SpecsIo.getResource("pt/up/fe/comp/initial/semanticanalysis/" + filename));
    }

    // --- Existing Test (Improved) ---
    @Test
    public void undeclaredVariable() {
        JmmSemanticsResult result = analyzeTestFile("UndeclaredVariable.jmm");
        TestUtils.mustFail(result.getReports());
        List<Report> errors = result.getReports(ReportType.ERROR);
        assertEquals("Should detect 1 undeclared variable error", 1, errors.size());
        assertTrue("Error message should mention 'undeclared'",
                errors.get(0).getMessage().toLowerCase().contains("undeclared"));
    }

    // --- New Negative Tests (Expect Errors) ---
    @Test
    public void typeMismatchAssignment() {
        JmmSemanticsResult result = analyzeTestFile("TypeMismatchAssignment.jmm");
        TestUtils.mustFail(result.getReports());
        assertTrue("Should report incompatible types",
                result.getReports().stream()
                        .anyMatch(report -> report.getMessage().contains("incompatible types")));
    }

    @Test
    public void arrayIndexNotInteger() {
        JmmSemanticsResult result = analyzeTestFile("ArrayIndexNotInteger.jmm");
        TestUtils.mustFail(result.getReports());
        assertTrue("Should reject non-integer array index",
                result.getReports().stream()
                        .anyMatch(report -> report.getMessage().contains("array index must be int")));
    }

    @Test
    public void nonBooleanCondition() {
        JmmSemanticsResult result = analyzeTestFile("NonBooleanCondition.jmm");
        TestUtils.mustFail(result.getReports());
        assertTrue("Should require boolean in condition",
                result.getReports().stream()
                        .anyMatch(report -> report.getMessage().contains("condition must be boolean")));
    }

    @Test
    public void thisInStaticMethod() {
        JmmSemanticsResult result = analyzeTestFile("ThisInStaticMethod.jmm");
        TestUtils.mustFail(result.getReports());
        assertTrue("Should forbid 'this' in static method",
                result.getReports().stream()
                        .anyMatch(report -> report.getMessage().contains("static context")));
    }

    @Test
    public void invalidMethodOverride() {
        JmmSemanticsResult result = analyzeTestFile("InvalidMethodOverride.jmm");
        TestUtils.mustFail(result.getReports());
        assertTrue("Should detect method signature mismatch",
                result.getReports().stream()
                        .anyMatch(report -> report.getMessage().contains("method signature")));
    }

    // --- New Positive Tests (Expect No Errors) ---
    @Test
    public void validArrayOperations() {
        JmmSemanticsResult result = analyzeTestFile("ValidArrayOperations.jmm");
        TestUtils.noErrors(result.getReports());
    }

    @Test
    public void validMethodOverriding() {
        JmmSemanticsResult result = analyzeTestFile("ValidMethodOverride.jmm");
        TestUtils.noErrors(result.getReports());
    }

    @Test
    public void validThisUsage() {
        JmmSemanticsResult result = analyzeTestFile("ValidThisUsage.jmm");
        TestUtils.noErrors(result.getReports());
    }

    // --- Edge Case: Circular Inheritance ---
    @Test
    public void circularInheritance() {
        JmmSemanticsResult result = analyzeTestFile("CircularInheritance.jmm");
        TestUtils.mustFail(result.getReports());
        assertTrue("Should detect inheritance cycle",
                result.getReports().stream()
                        .anyMatch(report -> report.getMessage().contains("circular inheritance")));
    }

    // --- Edge Case: Private Field Access ---
    @Test
    public void privateFieldAccess() {
        JmmSemanticsResult result = analyzeTestFile("PrivateFieldAccess.jmm");
        TestUtils.mustFail(result.getReports());
        assertTrue("Should prevent accessing private field",
                result.getReports().stream()
                        .anyMatch(report -> report.getMessage().contains("private field")));
    }
}