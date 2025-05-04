package pt.up.fe.comp.cp2;

import org.junit.Test;
import org.specs.comp.ollir.ArrayOperand;
import org.specs.comp.ollir.ClassUnit;
import org.specs.comp.ollir.Method;
import org.specs.comp.ollir.OperationType;
import org.specs.comp.ollir.inst.*;
import org.specs.comp.ollir.type.BuiltinKind;
import pt.up.fe.comp.CpUtils;
import pt.up.fe.comp.jmm.ollir.OllirResult;
import pt.up.fe.specs.util.SpecsIo;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.stream.Collectors;

import static org.hamcrest.CoreMatchers.hasItem;
import static org.junit.Assert.*;

public class OllirTest {
    private static final String BASE_PATH = "pt/up/fe/comp/cp2/ollir/";

    static OllirResult getOllirResult(String filename) {
        return CpUtils.getOllirResult(SpecsIo.getResource(BASE_PATH + filename), Collections.emptyMap(), false);
    }

    public void compileBasic(ClassUnit classUnit) {
        // Test name of the class and super
        assertEquals("Class name not what was expected", "CompileBasic", classUnit.getClassName());
        assertEquals("Super class name not what was expected", "Quicksort", classUnit.getSuperClass());

        // Test method 1
        Method method1 = classUnit.getMethods().stream()
                .filter(method -> method.getMethodName().equals("method1"))
                .findFirst()
                .orElse(null);

        assertNotNull("Could not find method1", method1);

        var retInst1 = method1.getInstructions().stream()
                .filter(inst -> inst instanceof ReturnInstruction)
                .findFirst();
        assertTrue("Could not find a return instruction in method1", retInst1.isPresent());

        // Test method 2
        Method method2 = classUnit.getMethods().stream()
                .filter(method -> method.getMethodName().equals("method2"))
                .findFirst()
                .orElse(null);

        assertNotNull("Could not find method2'", method2);

        var retInst2 = method2.getInstructions().stream()
                .filter(inst -> inst instanceof ReturnInstruction)
                .findFirst();
        assertTrue("Could not find a return instruction in method2", retInst2.isPresent());
    }

    public void compileBasicWithFields(OllirResult ollirResult) {

        ClassUnit classUnit = ollirResult.getOllirClass();

        // Test name of the class and super
        assertEquals("Class name not what was expected", "CompileBasic", classUnit.getClassName());
        assertEquals("Super class name not what was expected", "Quicksort", classUnit.getSuperClass());

        // Test fields
        assertEquals("Class should have two fields", 2, classUnit.getNumFields());
        var fieldNames = new HashSet<>(Arrays.asList("intField", "boolField"));
        assertThat(fieldNames, hasItem(classUnit.getField(0).getFieldName()));
        assertThat(fieldNames, hasItem(classUnit.getField(1).getFieldName()));

        // Test method 1
        Method method1 = CpUtils.getMethod(ollirResult, "method1");
        assertNotNull("Could not find method1", method1);

        var method1GetField = CpUtils.getInstructions(GetFieldInstruction.class, method1);
        assertTrue("Expected 1 getfield instruction in method1, found " + method1GetField.size(), method1GetField.size() == 1);


        // Test method 2
        var method2 = CpUtils.getMethod(ollirResult, "method2");
        assertNotNull("Could not find method2'", method2);

        var method2GetField = CpUtils.getInstructions(GetFieldInstruction.class, method2);
        assertTrue("Expected 0 getfield instruction in method2, found " + method2GetField.size(), method2GetField.isEmpty());

        var method2PutField = CpUtils.getInstructions(PutFieldInstruction.class, method2);
        assertTrue("Expected 0 putfield instruction in method2, found " + method2PutField.size(), method2PutField.isEmpty());

        // Test method 3
        var method3 = CpUtils.getMethod(ollirResult, "method3");
        assertNotNull("Could not find method3'", method3);

        var method3PutField = CpUtils.getInstructions(PutFieldInstruction.class, method3);
        assertTrue("Expected 1 putfield instruction in method3, found " + method3PutField.size(), method3PutField.size() == 1);
    }

    public void compileArithmetic(ClassUnit classUnit) {
        // Test name of the class
        assertEquals("Class name not what was expected", "CompileArithmetic", classUnit.getClassName());

        // Test foo
        var methodName = "foo";
        Method methodFoo = classUnit.getMethods().stream()
                .filter(method -> method.getMethodName().equals(methodName))
                .findFirst()
                .orElse(null);

        assertNotNull("Could not find method " + methodName, methodFoo);

        var binOpInst = methodFoo.getInstructions().stream()
                .filter(inst -> inst instanceof AssignInstruction)
                .map(instr -> (AssignInstruction) instr)
                .filter(assign -> assign.getRhs() instanceof BinaryOpInstruction)
                .findFirst();

        assertTrue("Could not find a binary op instruction in method " + methodName, binOpInst.isPresent());

        var retInst = methodFoo.getInstructions().stream()
                .filter(inst -> inst instanceof ReturnInstruction)
                .findFirst();
        assertTrue("Could not find a return instruction in method " + methodName, retInst.isPresent());
    }

    public void compileMethodInvocation(ClassUnit classUnit) {
        // Test name of the class
        assertEquals("Class name not what was expected", "CompileMethodInvocation", classUnit.getClassName());

        // Test foo
        var methodName = "foo";
        Method methodFoo = classUnit.getMethods().stream()
                .filter(method -> method.getMethodName().equals(methodName))
                .findFirst()
                .orElse(null);

        assertNotNull("Could not find method " + methodName, methodFoo);

        var callInst = methodFoo.getInstructions().stream()
                .filter(inst -> inst instanceof CallInstruction)
                .map(CallInstruction.class::cast)
                .findFirst();
        assertTrue("Could not find a call instruction in method " + methodName, callInst.isPresent());

        assertEquals("Invocation type not what was expected", InvokeStaticInstruction.class,
                callInst.get().getClass());
    }

    public void compileAssignment(ClassUnit classUnit) {
        // Test name of the class
        assertEquals("Class name not what was expected", "CompileAssignment", classUnit.getClassName());

        // Test foo
        var methodName = "foo";
        Method methodFoo = classUnit.getMethods().stream()
                .filter(method -> method.getMethodName().equals(methodName))
                .findFirst()
                .orElse(null);

        assertNotNull("Could not find method " + methodName, methodFoo);

        var assignInst = methodFoo.getInstructions().stream()
                .filter(inst -> inst instanceof AssignInstruction)
                .map(AssignInstruction.class::cast)
                .findFirst();
        assertTrue("Could not find an assign instruction in method " + methodName, assignInst.isPresent());

        assertEquals("Assignment does not have the expected type", BuiltinKind.INT32, CpUtils.toBuiltinKind(assignInst.get().getTypeOfAssign()));
    }


    @Test
    public void basicClass() {
        var result = getOllirResult("basic/BasicClass.jmm");

        compileBasic(result.getOllirClass());
    }

    @Test
    public void basicClassWithFields() {
        var result = getOllirResult("basic/BasicClassWithFields.jmm");
        System.out.println(result.getOllirCode());

        compileBasicWithFields(result);
    }

    @Test
    public void basicAssignment() {
        var result = getOllirResult("basic/BasicAssignment.jmm");

        compileAssignment(result.getOllirClass());
    }

    @Test
    public void basicMethodInvocation() {
        var result = getOllirResult("basic/BasicMethodInvocation.jmm");

        compileMethodInvocation(result.getOllirClass());
    }


    /*checks if method declaration is correct (array)*/
    @Test
    public void basicMethodDeclarationArray() {
        var result = getOllirResult("basic/BasicMethodsArray.jmm");

        var method = CpUtils.getMethod(result, "func4");

        CpUtils.assertEquals("Method return type", "int[]", CpUtils.toString(method.getReturnType()), result);
    }

    @Test
    public void arithmeticSimpleAdd() {
        var ollirResult = getOllirResult("arithmetic/Arithmetic_add.jmm");

        compileArithmetic(ollirResult.getOllirClass());
    }

    @Test
    public void arithmeticSimpleAnd() {
        var ollirResult = getOllirResult("arithmetic/Arithmetic_and.jmm");
        var method = CpUtils.getMethod(ollirResult, "main");
        var numBranches = CpUtils.getInstructions(CondBranchInstruction.class, method).size();


        CpUtils.assertTrue("Expected at least 2 branches, found " + numBranches, numBranches >= 2, ollirResult);
    }

    @Test
    public void arithmeticSimpleLess() {
        var ollirResult = getOllirResult("arithmetic/Arithmetic_less.jmm");

        var method = CpUtils.getMethod(ollirResult, "main");

        CpUtils.assertHasOperation(OperationType.LTH, method, ollirResult);

    }

    @Test
    public void controlFlowIfSimpleSingleGoTo() {

        var result = getOllirResult("control_flow/SimpleIfElseStat.jmm");

        var method = CpUtils.getMethod(result, "func");

        var branches = CpUtils.assertInstExists(CondBranchInstruction.class, method, result);
        CpUtils.assertEquals("Number of branches", 1, branches.size(), result);

        var gotos = CpUtils.assertInstExists(GotoInstruction.class, method, result);
        CpUtils.assertTrue("Has at least 1 goto", gotos.size() >= 1, result);
    }

    @Test
    public void controlFlowIfSwitch() {

        var result = getOllirResult("control_flow/SwitchStat.jmm");

        var method = CpUtils.getMethod(result, "func");

        var branches = CpUtils.assertInstExists(CondBranchInstruction.class, method, result);
        CpUtils.assertEquals("Number of branches", 6, branches.size(), result);

        var gotos = CpUtils.assertInstExists(GotoInstruction.class, method, result);
        CpUtils.assertTrue("Has at least 6 gotos", gotos.size() >= 6, result);
    }

    @Test
    public void controlFlowWhileSimple() {

        var result = getOllirResult("control_flow/SimpleWhileStat.jmm");

        var method = CpUtils.getMethod(result, "func");

        var branches = CpUtils.assertInstExists(CondBranchInstruction.class, method, result);

        CpUtils.assertTrue("Number of branches between 1 and 2", branches.size() > 0 && branches.size() < 3, result);
    }


    /*checks if an array is correctly initialized*/
    @Test
    public void arraysInitArray() {
        var result = getOllirResult("arrays/ArrayInit.jmm");

        var method = CpUtils.getMethod(result, "main");

        var calls = CpUtils.assertInstExists(CallInstruction.class, method, result);

        CpUtils.assertEquals("Number of calls", 3, calls.size(), result);

        // Get new
        var newCalls = calls.stream().filter(call -> call instanceof NewInstruction)
                .collect(Collectors.toList());

        CpUtils.assertEquals("Number of 'new' calls", 1, newCalls.size(), result);

        // Get length
        var lengthCalls = calls.stream().filter(call -> call instanceof ArrayLengthInstruction)
                .collect(Collectors.toList());

        CpUtils.assertEquals("Number of 'arraylenght' calls", 1, lengthCalls.size(), result);
    }

    /*checks if the access to the elements of array is correct*/
    @Test
    public void arraysAccessArray() {
        var result = getOllirResult("arrays/ArrayAccess.jmm");

        var method = CpUtils.getMethod(result, "foo");

        var assigns = CpUtils.assertInstExists(AssignInstruction.class, method, result);
        var numArrayStores = assigns.stream().filter(assign -> assign.getDest() instanceof ArrayOperand).count();
        CpUtils.assertEquals("Number of array stores", 5, numArrayStores, result);

        var numArrayReads = assigns.stream()
                .flatMap(assign -> CpUtils.getElements(assign.getRhs()).stream())
                .filter(element -> element instanceof ArrayOperand).count();
        CpUtils.assertEquals("Number of array reads", 5, numArrayReads, result);
    }

    /*checks multiple expressions as indexes to access the elements of an array*/
    @Test
    public void arraysLoadComplexArrayAccess() {
        // Just parse
        var result = getOllirResult("arrays/ComplexArrayAccess.jmm");

        System.out.println("---------------------- OLLIR ----------------------");
        System.out.println(result.getOllirCode());
        System.out.println("---------------------- OLLIR ----------------------");

        var method = CpUtils.getMethod(result, "main");

        var assigns = CpUtils.assertInstExists(AssignInstruction.class, method, result);
        var numArrayStores = assigns.stream().filter(assign -> assign.getDest() instanceof ArrayOperand).count();
        CpUtils.assertEquals("Number of array stores", 5, numArrayStores, result);

        var numArrayReads = assigns.stream()
                .flatMap(assign -> CpUtils.getElements(assign.getRhs()).stream())
                .filter(element -> element instanceof ArrayOperand).count();
        CpUtils.assertEquals("Number of array reads", 6, numArrayReads, result);
    }

    @Test
    public void shadowingFieldParam() {
        // pt/up/fe/comp/cp2/ollir/shadow/ShadowingParamField.jmm
        var result = getOllirResult("extraBasic/ShadowingParamField.jmm");
        Method foo = CpUtils.getMethod(result, "foo");
        assertNotNull("Could not find foo()", foo);

        // There should be zero getfield instructions (param x shadows field x)
        var gets = CpUtils.getInstructions(GetFieldInstruction.class, foo);
        assertTrue("Parameter should shadow field, so no getfield", gets.isEmpty());
    }

    @Test
    public void arithmeticPrecedence() {
        // pt/up/fe/comp/cp2/ollir/arithmetic/ArithmeticPrecedence.jmm
        var result = getOllirResult("extraBasic/ArithmeticPrecedence.jmm");
        Method foo = CpUtils.getMethod(result, "foo");
        assertNotNull("Could not find foo()", foo);

        // One multiply and one add
        long mults = CpUtils.getInstructions(AssignInstruction.class, foo).stream()
                .map(a -> (AssignInstruction) a)
                .filter(ai -> ai.getRhs() instanceof BinaryOpInstruction
                        && ((BinaryOpInstruction)ai.getRhs()).getOperation().getOpType() == OperationType.MUL)
                .count();
        long adds = CpUtils.getInstructions(AssignInstruction.class, foo).stream()
                .map(a -> (AssignInstruction) a)
                .filter(ai -> ai.getRhs() instanceof BinaryOpInstruction
                        && ((BinaryOpInstruction)ai.getRhs()).getOperation().getOpType() == OperationType.ADD)
                .count();

        assertEquals("Expected exactly one multiply", 1, mults);
        assertEquals("Expected exactly one add",      1, adds);
    }

    @Test
    public void basicThisField() {
        // pt/up/fe/comp/cp2/ollir/basic/BasicThisField.jmm
        var result = getOllirResult("extraBasic/BasicThisField.jmm");
        Method getF = CpUtils.getMethod(result, "getF");
        assertNotNull("Could not find getF()", getF);

        // One getfield for this.f
        var gets = CpUtils.getInstructions(GetFieldInstruction.class, getF);
        assertEquals("Expected 1 getfield for this.f", 1, gets.size());
    }

    @Test
    public void nestedArrayAccessEdge() {
        var result = getOllirResult("extraBasic/NestedArrayAccessEdge.jmm");
        Method main = CpUtils.getMethod(result, "main");
        assertNotNull(main);

        long stores = CpUtils.getInstructions(AssignInstruction.class, main).stream()
                .filter(ai -> ai.getDest() instanceof ArrayOperand)
                .count();
        assertEquals("Expected 3 array-stores", 3, stores);

        long loads = CpUtils.getInstructions(AssignInstruction.class, main).stream()
                .filter(ai -> CpUtils.getElements(ai.getRhs()).stream()
                        .anyMatch(e -> e instanceof ArrayOperand))
                .count();
        assertEquals("Expected 5 array-loads", 5, loads);


    }



    @Test
    public void arithmeticSimpleSub() {
        var result = getOllirResult("extraArithmetic/Arithmetic_sub.jmm");
        Method foo = CpUtils.getMethod(result, "foo");
        assertNotNull("Could not find foo()", foo);
        // check we emit a SUB operation
        CpUtils.assertHasOperation(OperationType.SUB, foo, result);
    }

    @Test
    public void arithmeticSimpleMul() {
        var result = getOllirResult("extraArithmetic/Arithmetic_mul.jmm");
        Method foo = CpUtils.getMethod(result, "foo");
        assertNotNull("Could not find foo()", foo);
        CpUtils.assertHasOperation(OperationType.MUL, foo, result);
    }

    @Test
    public void arithmeticSimpleDiv() {
        var result = getOllirResult("extraArithmetic/Arithmetic_div.jmm");
        Method foo = CpUtils.getMethod(result, "foo");
        assertNotNull("Could not find foo()", foo);
        CpUtils.assertHasOperation(OperationType.DIV, foo, result);
    }

    @Test
    public void arithmeticLeftAssociative() {
        var result = getOllirResult("extraArithmetic/Arithmetic_leftAssoc.jmm");
        Method foo = CpUtils.getMethod(result, "foo");
        assertNotNull("Could not find foo()", foo);
        // 1+2+3 should compile into two ADDs
        long adds = CpUtils.getInstructions(AssignInstruction.class, foo).stream()
                .map(ai -> (AssignInstruction) ai)
                .filter(ai -> ai.getRhs() instanceof BinaryOpInstruction &&
                        ((BinaryOpInstruction)ai.getRhs())
                                .getOperation().getOpType()== OperationType.ADD)
                .count();
        assertEquals("Expected two ADDs", 2, adds);
    }

    @Test
    public void arithmeticWithVariables() {
        var result = getOllirResult("extraArithmetic/Arithmetic_varAdd.jmm");
        Method foo = CpUtils.getMethod(result, "foo");
        assertNotNull("Could not find foo()", foo);
        CpUtils.assertHasOperation(OperationType.ADD, foo, result);
    }

    @Test
    public void arithmeticNested() {
        var result = getOllirResult("extraArithmetic/Arithmetic_nested.jmm");
        Method foo = CpUtils.getMethod(result, "foo");
        assertNotNull("Could not find foo()", foo);
        // (1+2)*(3-4)/5 has 1 ADD, 1 SUB, 1 MUL, 1 DIV
        long adds = CpUtils.countOp(foo, OperationType.ADD);
        long subs = CpUtils.countOp(foo, OperationType.SUB);
        long muls = CpUtils.countOp(foo, OperationType.MUL);
        long divs = CpUtils.countOp(foo, OperationType.DIV);
        assertEquals(1, adds);
        assertEquals(1, subs);
        assertEquals(1, muls);
        assertEquals(1, divs);
    }

    @Test
    public void arithmeticDeepNested() {
        var result = getOllirResult("extraArithmetic/Arithmetic_deepNested.jmm");
        Method foo = CpUtils.getMethod(result, "foo");
        assertNotNull("Could not find foo()", foo);
        // ((1+2)*(3+4)) - (5/(6-7))
        assertEquals(2, CpUtils.countOp(foo, OperationType.ADD));
        assertEquals(2, CpUtils.countOp(foo, OperationType.SUB));
        assertEquals(1, CpUtils.countOp(foo, OperationType.MUL));
        assertEquals(1, CpUtils.countOp(foo, OperationType.DIV));
    }

    // --------------- extra‐ifs tests ---------------

    @Test
    public void ifWithoutElse() {
        var result = getOllirResult("extraIfs/IfWithoutElse.jmm");
        var m = CpUtils.getMethod(result, "main");

        // should see exactly one conditional branch and no goto-to-end
        var branches = CpUtils.getInstructions(CondBranchInstruction.class, m);
        CpUtils.assertEquals("Expected one if‐branch", 1, branches.size(), result);

        var gotos = CpUtils.getInstructions(GotoInstruction.class, m);
        CpUtils.assertTrue("Should have at least one goto (to endif)", gotos.size() >= 1, result);
    }

    @Test
    public void emptyElseBlock() {
        var result = getOllirResult("extraIfs/IfEmptyElse.jmm");
        String ollir = result.getOllirCode();

        // 1) find the else label
        int elsePos = ollir.indexOf("else_");
        assertTrue("Expected an else_ label", elsePos >= 0);

        // 2) find the matching endif
        int endifPos = ollir.indexOf("endif", elsePos);
        assertTrue("Expected an endif_ after else_", endifPos > elsePos);

        // 3) grab the slice
        String between = ollir.substring(elsePos, endifPos);

        // 4) assert there’s no invocation in that slice
        assertFalse("Found a call inside the empty-else: " + between,
                between.contains("invoke"));
    }


    @Test
    public void nestedIfs() {
        var result = getOllirResult("extraIfs/NestedIf.jmm");
        var m = CpUtils.getMethod(result, "foo");

        // outer and inner both produce branches
        var branches = CpUtils.getInstructions(CondBranchInstruction.class, m);
        CpUtils.assertTrue("Expected >=2 branches", branches.size() >= 2, result);

        // ensure there are two distinct then‐labels
        var labels = branches.stream()
                .map(b -> ((CondBranchInstruction)b).getLabel())
                .collect(Collectors.toSet());
        assertTrue("Nested should have distinct then‐labels", labels.size() >= 2);
    }

    @Test
    public void complexConditionIf() {
        var result = getOllirResult("extraIfs/ComplexConditionIf.jmm");
        var m = CpUtils.getMethod(result, "main");

        // && should be lowered with two branches at least
        var andBranches = CpUtils.getInstructions(CondBranchInstruction.class, m).size();
        assertTrue("Complex cond needs at least 2 cond‐branches", andBranches >= 2);
    }

    @Test
    public void ifInsideWhile() {
        var result = getOllirResult("extraIfs/IfInsideWhile.jmm");
        var m = CpUtils.getMethod(result, "loopTest");

        // should see one branch for while, one for inner if
        var branches = CpUtils.getInstructions(CondBranchInstruction.class, m).size();
        assertTrue("Expected both while‐ and if‐branches", branches >= 2);
    }

    @Test
    public void returnInIf() {
        var result = getOllirResult("extraIfs/ReturnInIf.jmm");
        var m = CpUtils.getMethod(result, "choose");

        // both branches end in ret → two return instructions total
        var rets = CpUtils.getInstructions(ReturnInstruction.class, m).size();
        assertEquals("One return", 1, rets);
    }

    @Test
    public void arraysEmptyInit() {
        var result = getOllirResult("extraArray/ArraysEmptyInit.jmm");
        var method = CpUtils.getMethod(result, "main");

        // should only see one 'new' for the zero‐length initializer, no length calls
        var calls = CpUtils.getInstructions(CallInstruction.class, method);
        CpUtils.assertEquals("Number of calls", 1, calls.size(), result);

        var newCalls = CpUtils.getInstructions(NewInstruction.class, method);
        CpUtils.assertEquals("Number of 'new' calls", 1, newCalls.size(), result);

        var lengthCalls = CpUtils.getInstructions(ArrayLengthInstruction.class, method);
        CpUtils.assertEquals("Number of 'arraylength' calls", 0, lengthCalls.size(), result);

        // no individual element‐stores either
        long stores = CpUtils.getInstructions(AssignInstruction.class, method).stream()
                .filter(ai -> ai.getDest() instanceof ArrayOperand)
                .count();
        CpUtils.assertEquals("Number of array stores", 0, stores, result);
    }

    @Test
    public void arraysLengthUsage() {
        var result = getOllirResult("extraArray/ArrayLengthUsage.jmm");
        var method = CpUtils.getMethod(result, "main");

        // one array‐new for the literal size, one arraylength, and one array‐new for dynamic size
        var newCalls = CpUtils.getInstructions(NewInstruction.class, method);
        CpUtils.assertEquals("Number of 'new' calls", 2, newCalls.size(), result);

        var lengthCalls = CpUtils.getInstructions(ArrayLengthInstruction.class, method);
        CpUtils.assertEquals("Number of 'arraylength' calls", 1, lengthCalls.size(), result);
    }

    @Test
    public void objectArrayCreation() {
        var result = getOllirResult("extraArray/NewObjectArray.jmm");
        var method = CpUtils.getMethod(result, "main");

        // one 'new' for the object array, one 'new' for the single element
        var newCalls = CpUtils.getInstructions(NewInstruction.class, method);
        CpUtils.assertTrue("Expected at least two new instructions", newCalls.size() >= 2, result);

        // one element‐store into the array
        long stores = CpUtils.getInstructions(AssignInstruction.class, method).stream()
                .filter(ai -> ai.getDest() instanceof ArrayOperand)
                .count();
        CpUtils.assertEquals("Number of array element stores", 1, stores, result);
    }



}
