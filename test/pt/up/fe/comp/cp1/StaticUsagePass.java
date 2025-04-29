package pt.up.fe.comp.cp1;

import org.junit.Test;
import pt.up.fe.comp.TestUtils;
import pt.up.fe.specs.util.SpecsIo;

import static pt.up.fe.comp.TestUtils.*;

/**
 * Semantic tests for StaticUsagePass using actual .jmm test cases.
 * Resource files should be placed under src/test/resources/pt/up/fe/comp/cp1/staticpass/
 */
public class StaticUsagePass {

    @Test
    public void noStaticViolation() {
        var result = TestUtils.analyse(
                SpecsIo.getResource("pt/up/fe/comp/cp1/staticpass/NoStaticViolation.jmm")
        );
        noErrors(result);
    }

    @Test
    public void staticFieldUsageFails() {
        var result = TestUtils.analyse(
                SpecsIo.getResource("pt/up/fe/comp/cp1/staticpass/StaticFieldUsage.jmm")
        );
        mustFail(result);
    }

    @Test
    public void staticThisUsageFails() {
        var result = TestUtils.analyse(
                SpecsIo.getResource("pt/up/fe/comp/cp1/staticpass/StaticThisUsage.jmm.jmm")
        );
        mustFail(result);
    }

    @Test
    public void staticFieldAndThisUsageFails() {
        var result = TestUtils.analyse(
                SpecsIo.getResource("pt/up/fe/comp/cp1/staticpass/StaticFieldAndThisUsage.jmm")
        );
        mustFail(result);
    }
}
