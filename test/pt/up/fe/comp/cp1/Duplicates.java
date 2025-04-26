package pt.up.fe.comp.cp1;

import org.junit.Test;
import pt.up.fe.comp.TestUtils;
import pt.up.fe.specs.util.SpecsIo;
import pt.up.fe.comp.jmm.analysis.JmmSemanticsResult;

import static pt.up.fe.comp.TestUtils.*;

/**
 * Semantic tests for DuplicateSymbolPass using actual .jmm test cases.
 */
public class Duplicates {

    @Test
    public void duplicateImport() {
        JmmSemanticsResult result = TestUtils.analyse(
                SpecsIo.getResource("pt/up/fe/comp/cp1/duplicates/DuplicateImport.jmm")
        );
        mustFail(result);
    }

    @Test
    public void duplicateField() {
        JmmSemanticsResult result = TestUtils.analyse(
                SpecsIo.getResource("pt/up/fe/comp/cp1/duplicates/DuplicateField.jmm")
        );
        mustFail(result);
    }

    @Test
    public void duplicateMethod() {
        JmmSemanticsResult result = TestUtils.analyse(
                SpecsIo.getResource("pt/up/fe/comp/cp1/duplicates/DuplicateMethod.jmm")
        );
        mustFail(result);
    }

    @Test
    public void noDuplicates() {
        JmmSemanticsResult result = TestUtils.analyse(
                SpecsIo.getResource("pt/up/fe/comp/cp1/duplicates/NoDuplicates.jmm")
        );
        noErrors(result);
    }
}