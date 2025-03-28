package pt.up.fe.comp.initial;

import org.junit.Test;
import pt.up.fe.comp.TestUtils;
import pt.up.fe.comp.jmm.analysis.JmmSemanticsResult;
import pt.up.fe.specs.util.SpecsIo;

import static org.junit.Assert.*;

public class SymbolTableTest {

	static JmmSemanticsResult getSemanticsResult(String filename) {
		return TestUtils.analyse(SpecsIo.getResource("pt/up/fe/comp/initial/symboltable/" + filename));
	}

	static JmmSemanticsResult test(String filename, boolean fail) {
		var semantics = getSemanticsResult(filename);
		if (fail) {
			TestUtils.mustFail(semantics.getReports());
		} else {
			TestUtils.noErrors(semantics.getReports());
		}
		return semantics;
	}

	@Test
	public void testClassName() {
		var semantics = test("Class.jmm", false);
		assertEquals("Class", semantics.getSymbolTable().getClassName());
	}

	@Test
	public void testMethods() {
		var semantics = test("Methods.jmm", false);
		var st = semantics.getSymbolTable();
		var methods = st.getMethods();
		assertEquals(1, methods.size());

		var method = methods.get(0);
		var ret = st.getReturnType(method);
		assertEquals("int", ret.getName());

		var numParameters = st.getParameters(method).size();
		assertEquals(1, numParameters);
	}

	@Test
	public void SuperClass() {
		var semantics = test("SuperClass.jmm", false);
		var st = semantics.getSymbolTable();
		assertEquals("ParentClass", st.getSuper());
	}

	@Test
	public void MethodOverloading() {
		var semantics = test("MethodOverloading.jmm", false);
		var st = semantics.getSymbolTable();
		var methods = st.getMethods().stream()
				.filter(m -> m.equals("method"))
				.toList();
		assertEquals(2, methods.size());
		var method1Params = st.getParameters(methods.get(0));
		assertEquals(1, method1Params.size());
		var method2Params = st.getParameters(methods.get(1));
		assertEquals(2, method2Params.size());
	}

	@Test
	public void NoMethods() {
		var semantics = test("NoMethods.jmm", false);
		var st = semantics.getSymbolTable();
		assertEquals(0, st.getMethods().size());
	}

	@Test
	public void MultipleFields() {
		var semantics = test("MultipleFields.jmm", false);
		var st = semantics.getSymbolTable();
		var fields = st.getFields();
		assertEquals(3, fields.size());
		assertEquals("int", fields.get(0).getType().getName());
		assertEquals("boolean", fields.get(1).getType().getName());
		var fieldC = fields.get(2);
		assertEquals("int", fieldC.getType().getName());
		assertTrue(fieldC.getType().isArray());
	}

	@Test
	public void VoidReturnType() {
		var semantics = test("VoidReturn.jmm", false);
		var st = semantics.getSymbolTable();
		var methods = st.getMethods();
		assertEquals(1, methods.size());
		var returnType = st.getReturnType(methods.get(0));
		assertEquals("void", returnType.getName());
	}

	@Test
	public void DuplicateParameters() {
		var semantics = test("DuplicateParams.jmm", true);
		var reports = semantics.getReports();
		assertTrue(reports.stream()
				.anyMatch(report -> report.getMessage().contains("Duplicate parameter")));
	}

	@Test
	public void MethodAndFieldSameName() {
		var semantics = test("MethodFieldSameName.jmm", false);
		var st = semantics.getSymbolTable();
		assertTrue(st.getFields().stream().anyMatch(f -> f.getName().equals("name")));
		assertTrue(st.getMethods().contains("name"));
	}
}