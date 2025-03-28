/**
 * Copyright 2022 SPeCS.
 * <p>
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file except in compliance with
 * the License. You may obtain a copy of the License at
 * <p>
 * http://www.apache.org/licenses/LICENSE-2.0
 * <p>
 * Unless required by applicable law or agreed to in writing, software distributed under the License is distributed on
 * an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied. See the License for the
 * specific language governing permissions and limitations under the License. under the License.
 */

package pt.up.fe.comp.initial;

import org.junit.Test;
import pt.up.fe.comp.TestUtils;

public class GrammarTest {


    private static final String INSTANCE_METHOD = "methodDecl";
    private static final String STATEMENT = "stmt";
    private static final String EXPRESSION = "expr";


    @Test
    public void testClass() {
        TestUtils.parseVerbose("class Foo {}");
    }


    @Test
    public void testInstanceMethodEmpty() {
        TestUtils.parseVerbose("int foo(int anInt) {return anInt;}",
                INSTANCE_METHOD);
    }

    @Test
    public void testStmtAssign() {
        TestUtils.parseVerbose("a=b;", STATEMENT);
    }

    @Test
    public void testExprId() {
        TestUtils.parseVerbose("a", EXPRESSION);
    }

    @Test
    public void testExprIntLiteral() {
        TestUtils.parseVerbose("9", EXPRESSION);
    }

    @Test
    public void testExprMult() {
        TestUtils.parseVerbose("2 * 3", EXPRESSION);
    }


    @Test
    public void testExprMultAddChain() {
        TestUtils.parseVerbose("1 * 2 + 3 * 4", EXPRESSION);
    }

    @Test
    public void testExprAdd() {
        TestUtils.parseVerbose("2 + 3", EXPRESSION);
    }

    @Test
    public void testEmptyClass() {
        TestUtils.parseVerbose("class Empty {}", "classDecl");
    }

    @Test
    public void testClassInheritance() {
        TestUtils.parseVerbose("class Child extends Parent {}", "classDecl");
    }

    @Test
    public void testMultipleImports() {
        TestUtils.parseVerbose("import a.b.c; import d.e.f; class Test {}", "program");
    }

    @Test
    public void testVarargsParameter() {
        TestUtils.parseVerbose("void process(int... args) { return args; }", "methodDecl");
    }

    @Test
    public void testMainMethodSyntax() {
        TestUtils.parseVerbose("public static void main(String[] args) {}", "methodDecl");
    }

    @Test
    public void testArrayDeclarationAndAssignment() {
        TestUtils.parseVerbose("int[] arr = new int[5];", "varDecl");
    }

    @Test
    public void testComplexMethodChaining() {
        TestUtils.parseVerbose("obj.getArray()[0].process(1);", "stmt");
    }

    @Test
    public void testNestedIfElse() {
        String code = "if (a) if (b) c; else d; else e;";
        TestUtils.parseVerbose(code, "stmt");
    }

    @Test
    public void testComplexWhileCondition() {
        TestUtils.parseVerbose("while (i < 10 && !done) { i++; }", "stmt");
    }

    @Test
    public void testArrayInitialization() {
        TestUtils.parseVerbose("int[] arr = [1, 2, 3];", "varDecl");
    }

    @Test
    public void testMultipleParameters() {
        TestUtils.parseVerbose("int sum(int a, int b) { return a+b; }", "methodDecl");
    }

    @Test
    public void testThisKeywordUsage() {
        TestUtils.parseVerbose("this.doSomething();", "stmt");
    }

    @Test
    public void testObjectArrayCreation() {
        TestUtils.parseVerbose("MyClass[] arr = new MyClass[10];", "varDecl");
    }

    @Test
    public void testParenthesizedExpressions() {
        TestUtils.parseVerbose("(a + b) * (c - d)", "expr");
    }

    @Test
    public void testMixedLogicalOperators() {
        TestUtils.parseVerbose("x < y && z > w", "expr");
    }

    @Test
    public void testUnaryNotOperator() {
        TestUtils.parseVerbose("if (!valid) { throw; }", "stmt");
    }

    @Test
    public void testNestedArrayAccess() {
        TestUtils.parseVerbose("matrix[5][10]", "expr");
    }

    @Test
    public void testMixedVarDeclAndStmt() {
        String code = "{ int x; x=5; int y; y=x; }";
        TestUtils.parseVerbose(code, "stmt");
    }

    @Test
    public void testComplexClassStructure() {
        String code = "class Complex { " +
                "int x; " +
                "void setX(int x) { this.x = x; } " +
                "int getX() { return x; } " +
                "}";
        TestUtils.parseVerbose(code, "classDecl");
    }

    @Test
    public void testDollarIdentifier() {
        TestUtils.parseVerbose("int $var$ = 42;", "varDecl");
    }
}
