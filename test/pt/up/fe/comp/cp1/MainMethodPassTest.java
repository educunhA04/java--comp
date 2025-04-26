package pt.up.fe.comp.cp1;

import org.junit.Test;
import pt.up.fe.comp.TestUtils;
import pt.up.fe.specs.util.SpecsIo;

import static pt.up.fe.comp.TestUtils.*;

/**
 * Semantic tests for MainMethodPass using actual .jmm test cases.
 * Place resource files under src/test/resources/pt/up/fe/comp/cp1/mainpass/
 */
public class MainMethodPassTest {

    @Test
    public void noMain() {
        var result = TestUtils.analyse(
                SpecsIo.getResource("pt/up/fe/comp/cp1/mainpass/NoMain.jmm")
        );
        noErrors(result);
    }

    @Test
    public void mainCorrect() {
        var result = TestUtils.analyse(
                SpecsIo.getResource("pt/up/fe/comp/cp1/mainpass/MainCorrect.jmm")
        );
        noErrors(result);
    }

    @Test
    public void mainNoArgs() {
        var result = TestUtils.analyse(
                SpecsIo.getResource("pt/up/fe/comp/cp1/mainpass/MainNoArgs.jmm")
        );
        mustFail(result);
    }

    @Test
    public void mainNonVoid() {
        var result = TestUtils.analyse(
                SpecsIo.getResource("pt/up/fe/comp/cp1/mainpass/MainNonVoid.jmm")
        );
        mustFail(result);
    }

    @Test
    public void mainWrongParamType() {
        var result = TestUtils.analyse(
                SpecsIo.getResource("pt/up/fe/comp/cp1/mainpass/MainWrongParamType.jmm")
        );
        mustFail(result);
    }

    @Test
    public void mainTooManyParams() {
        var result = TestUtils.analyse(
                SpecsIo.getResource("pt/up/fe/comp/cp1/mainpass/MainTooManyParams.jmm")
        );
        mustFail(result);
    }
}
