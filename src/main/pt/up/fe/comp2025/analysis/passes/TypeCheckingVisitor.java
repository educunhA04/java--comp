package pt.up.fe.comp2025.analysis.passes;

import pt.up.fe.comp.jmm.analysis.table.Symbol;
import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.analysis.table.Type;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.report.Report;
import pt.up.fe.comp.jmm.report.Stage;
import pt.up.fe.comp2025.analysis.AnalysisVisitor;
import pt.up.fe.comp2025.ast.Kind;
import pt.up.fe.specs.util.SpecsCheck;

import java.util.ArrayList;
import java.util.List;

/**
 * Checks all semantic rules related to types, declarations, varargs, etc.
 */
public class TypeCheckingVisitor extends AnalysisVisitor {

    private String currentMethod = null;  // track current method name
    private boolean currentMethodIsStatic = false; // track if current method is static
    private final List<String> imports = new ArrayList<>();
    private String className = null;
    private String superName = null;

    @Override
    public void buildVisitor() {
        // We register visits for nodes we need to check.
        addVisit(Kind.CLASS_DECL, this::visitClassDecl);
        addVisit(Kind.METHOD_DECL, this::visitMethodDecl);
        addVisit(Kind.RETURN_STMT, this::visitReturnStmt);
        addVisit(Kind.ASSIGN_STMT, this::visitAssignStmt);
        addVisit(Kind.BINARY_EXPR, this::visitBinaryExpr);
        addVisit(Kind.EXPR, this::visitExpr); // e.g. for general expression checks
        // If you have separate node kinds for IF, WHILE, etc., register them too:
        // addVisit(Kind.IF_STMT, this::visitIfStmt);
        // addVisit(Kind.WHILE_STMT, this::visitWhileStmt);
        // And so on...
    }

    private Void visitClassDecl(JmmNode classDecl, SymbolTable table) {
        // store className, superName, imports for checks
        className = table.getClassName();
        superName = table.getSuper(); // might be null
        imports.addAll(table.getImports());
        return null;
    }

    private Void visitMethodDecl(JmmNode methodDecl, SymbolTable table) {
        // read method name
        currentMethod = methodDecl.get("name");
        // check if method is static
        // you might have an attribute "isStatic" or do some other logic
        currentMethodIsStatic = methodDecl.hasAttribute("isStatic")
                && methodDecl.get("isStatic").equals("true");
        return null;
    }

    /**
     * Return statement: check that the expression's type matches the method's return type.
     */
    private Void visitReturnStmt(JmmNode returnStmt, SymbolTable table) {
        // The child expression of 'return'
        List<JmmNode> children = returnStmt.getChildren();
        if (children.isEmpty()) {
            // means 'return;' with no expression
            // if method return type != void, that's an error
            Type declaredRet = table.getReturnType(currentMethod);
            if (declaredRet != null && !declaredRet.getName().equals("void")) {
                addReport(Report.newError(
                        Stage.SEMANTIC,
                        returnStmt.getLine(),
                        returnStmt.getColumn(),
                        "Return statement with no expression in a non-void method.",
                        null
                ));
            }
            return null;
        }

        // if there's an expression
        JmmNode expr = children.get(0);
        Type exprType = getNodeType(expr, table);
        Type declaredRet = table.getReturnType(currentMethod);
        if (declaredRet == null) {
            // no return type info => error or assume 'void'
            return null;
        }

        // check compatibility
        if (!isTypeAssignable(declaredRet, exprType)) {
            addReport(Report.newError(
                    Stage.SEMANTIC,
                    returnStmt.getLine(),
                    returnStmt.getColumn(),
                    "Return type mismatch: method expects " + declaredRet + ", got " + exprType,
                    null
            ));
        }

        return null;
    }

    /**
     * Assignment: check that the left side is a declared variable, the right side is type-compatible.
     */
    private Void visitAssignStmt(JmmNode assignStmt, SymbolTable table) {
        // Typically you have two children: varRefExpr on left, expression on right
        // or the node might store them in attributes. Adjust as needed.
        List<JmmNode> children = assignStmt.getChildren();
        if (children.size() < 2) return null; // skip if malformed

        JmmNode lhs = children.get(0);
        JmmNode rhs = children.get(1);

        // check that lhs is a declared variable
        // (the UndeclaredVariable pass might handle this, but let's do a double-check)
        Type lhsType = getNodeType(lhs, table);
        Type rhsType = getNodeType(rhs, table);

        // check that type is assignable
        if (!isTypeAssignable(lhsType, rhsType)) {
            addReport(Report.newError(
                    Stage.SEMANTIC,
                    assignStmt.getLine(),
                    assignStmt.getColumn(),
                    "Incompatible assignment: " + lhsType + " = " + rhsType,
                    null
            ));
        }
        return null;
    }

    /**
     * Binary expression: check operator constraints (int + int, int < int => boolean, etc.).
     */
    private Void visitBinaryExpr(JmmNode binExpr, SymbolTable table) {
        // we assume binExpr has an attribute 'op' with e.g. "+", "-", "*", "/", "<", "&&"
        String op = binExpr.get("op");
        List<JmmNode> kids = binExpr.getChildren();
        if (kids.size() != 2) return null; // skip if malformed

        Type leftType = getNodeType(kids.get(0), table);
        Type rightType = getNodeType(kids.get(1), table);

        switch (op) {
            case "+":
            case "-":
            case "*":
            case "/":
                // must be int and int => int
                if (!leftType.equals(new Type("int", false)) ||
                        !rightType.equals(new Type("int", false))) {
                    addReport(Report.newError(
                            Stage.SEMANTIC,
                            binExpr.getLine(),
                            binExpr.getColumn(),
                            "Operator '" + op + "' expects int operands, got " + leftType + " and " + rightType,
                            null
                    ));
                }
                // also check array usage => not allowed for arithmetic
                break;
            case "<":
                // must be int < int => boolean
                if (!leftType.equals(new Type("int", false)) ||
                        !rightType.equals(new Type("int", false))) {
                    addReport(Report.newError(
                            Stage.SEMANTIC,
                            binExpr.getLine(),
                            binExpr.getColumn(),
                            "Operator '<' expects int operands, got " + leftType + " and " + rightType,
                            null
                    ));
                }
                break;
            case "&&":
                // must be boolean && boolean => boolean
                if (!leftType.equals(new Type("boolean", false)) ||
                        !rightType.equals(new Type("boolean", false))) {
                    addReport(Report.newError(
                            Stage.SEMANTIC,
                            binExpr.getLine(),
                            binExpr.getColumn(),
                            "Operator '&&' expects boolean operands, got " + leftType + " and " + rightType,
                            null
                    ));
                }
                break;
            default:
                // unknown operator?
                break;
        }

        return null;
    }

    /**
     * Generic expression visit. We can also check array access, 'this', etc. if not in other methods.
     */
    private Void visitExpr(JmmNode exprNode, SymbolTable table) {
        // e.g. if exprNode is an array access node => check array usage
        // or if exprNode is 'this' => check if static method
        // or if exprNode is method call => check method existence and argument types
        // This is highly dependent on your AST structure.
        return null;
    }

    // region Helper methods

    /**
     * Returns the type of a node by either:
     * - If it's a literal, deduce "int" or "boolean"
     * - If it's a variable reference, look up symbol table
     * - If it's a method call, check method's return type
     * - If it's an array access, the base type of the array
     * - If it's 'this', the declared class type (if not in static)
     * - ...
     */
    private Type getNodeType(JmmNode node, SymbolTable table) {
        // You can store the type in an attribute, or compute on the fly.
        // We'll do a simplistic approach:
        String kind = node.getKind();
        if (kind.equals("integerLiteral")) {
            return new Type("int", false);
        }
        if (kind.equals("booleanLiteral")) {
            return new Type("boolean", false);
        }
        if (kind.equals("varRefExpr")) {
            // check if varRef is a param, local, field, or imported class
            String varName = node.get("name");
            // 1) check params
            if (isParam(table, currentMethod, varName)) {
                return getParamType(table, currentMethod, varName);
            }
            // 2) check local
            if (isLocal(table, currentMethod, varName)) {
                return getLocalType(table, currentMethod, varName);
            }
            // 3) check field
            if (isField(table, varName)) {
                return getFieldType(table, varName);
            }
            // 4) check if it's an imported class name
            if (table.getImports().contains(varName)) {
                // references a class
                return new Type(varName, false); // or something
            }
            // else unknown => error
            return new Type("unknown", false);
        }
        if (kind.equals("this")) {
            // check if currentMethodIsStatic => error
            if (currentMethodIsStatic) {
                addReport(Report.newError(
                        Stage.SEMANTIC,
                        node.getLine(),
                        node.getColumn(),
                        "'this' cannot be used in a static method",
                        null
                ));
            }
            // else the type is the declared class
            return new Type(table.getClassName(), false);
        }
        // etc. handle array access, method call, etc.
        // default fallback:
        return new Type("unknown", false);
    }

    /**
     * Tells if one type can be assigned to another (handles same type, or e.g. class extends).
     */
    private boolean isTypeAssignable(Type target, Type source) {
        // simple checks: must have same base name if they're primitive
        if (target.getName().equals(source.getName()) && target.isArray() == source.isArray()) {
            return true;
        }
        // handle class extends
        // e.g., if source is "MyClass", target is "SuperClass", check if MyClass extends SuperClass
        // or if target is "Object" (assuming we treat that as a super for everything)
        // or do a simpler approach if your Java-- does not have real inheritance
        return false;
    }

    private boolean isParam(SymbolTable table, String methodName, String varName) {
        return table.getParameters(methodName).stream().anyMatch(p -> p.getName().equals(varName));
    }

    private Type getParamType(SymbolTable table, String methodName, String varName) {
        return table.getParameters(methodName).stream()
                .filter(p -> p.getName().equals(varName))
                .map(p -> p.getType())
                .findFirst().orElse(new Type("unknown", false));
    }

    private boolean isLocal(SymbolTable table, String methodName, String varName) {
        return table.getLocalVariables(methodName).stream().anyMatch(l -> l.getName().equals(varName));
    }

    private Type getLocalType(SymbolTable table, String methodName, String varName) {
        return table.getLocalVariables(methodName).stream()
                .filter(l -> l.getName().equals(varName))
                .map(l -> l.getType())
                .findFirst().orElse(new Type("unknown", false));
    }

    private boolean isField(SymbolTable table, String varName) {
        return table.getFields().stream().anyMatch(f -> f.getName().equals(varName));
    }

    private Type getFieldType(SymbolTable table, String varName) {
        return table.getFields().stream()
                .filter(f -> f.getName().equals(varName))
                .map(f -> f.getType())
                .findFirst().orElse(new Type("unknown", false));
    }

    /**
     * Example for method calls, if you have a node kind like "callExpr".
     * This is not used above but shows how you'd handle bullet points about varargs, etc.
     */
    private Type handleMethodCall(JmmNode callNode, SymbolTable table) {
        // read the method name from callNode, e.g. callNode.get("methodName")
        // check if the method belongs to 'this' class, an imported class, or an unimported external class => error
        // if it belongs to 'this' class, get the param types from symbol table
        // check argument count, type assignability, varargs usage
        // return the method's declared return type
        return new Type("unknown", false);
    }

    // endregion
}
