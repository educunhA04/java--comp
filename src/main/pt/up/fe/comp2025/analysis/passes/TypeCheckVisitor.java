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

public class TypeCheckVisitor extends AnalysisVisitor {

    private String currentMethod;
    private SymbolTable table;

    @Override
    public void buildVisitor() {
        addVisit(Kind.METHOD_DECL, this::visitMethodDecl);
        addVisit(Kind.RETURN_STMT, this::visitReturnStmt);
        addVisit(Kind.ASSIGN_STMT, this::visitAssignStmt);
        addVisit(Kind.IF_STMT, this::visitIfStmt);
        addVisit(Kind.WHILE_STMT, this::visitWhileStmt);
    }

    @Override
    public Void visit(JmmNode node, SymbolTable table) {
        this.table = table; // <- table correctly stored here
        super.visit(node, table);
        return null;
    }


    private Void visitMethodDecl(JmmNode method, SymbolTable table) {
        currentMethod = method.get("name");
        return null;
    }

    private Void visitReturnStmt(JmmNode returnStmt, SymbolTable table) {
        SpecsCheck.checkNotNull(currentMethod, () -> "Expected current method to be set");

        var methodReturnType = table.getReturnType(currentMethod);
        var exprType = getExprType(returnStmt.getChild(0));

        if (!isAssignable(methodReturnType, exprType)) {
            addReport(Report.newError(Stage.SEMANTIC, returnStmt.getLine(), returnStmt.getColumn(),
                    String.format("Return type mismatch: expected '%s', got '%s'.", methodReturnType, exprType), null));
        }
        return null;
    }

    private Void visitAssignStmt(JmmNode assignStmt, SymbolTable table) {
        SpecsCheck.checkNotNull(currentMethod, () -> "Expected current method to be set");

        var varName = assignStmt.get("name");
        Type varType = getVariableType(varName);

        if (varType == null) {
            addReport(Report.newError(Stage.SEMANTIC, assignStmt.getLine(), assignStmt.getColumn(),
                    String.format("Variable '%s' is not declared.", varName), null));
            return null;
        }

        var exprType = getExprType(assignStmt.getChild(0));

        if (!isAssignable(varType, exprType)) {
            addReport(Report.newError(Stage.SEMANTIC, assignStmt.getLine(), assignStmt.getColumn(),
                    String.format("Type mismatch: cannot assign '%s' to '%s'.", exprType, varType), null));
        }
        return null;
    }

    private Void visitIfStmt(JmmNode ifStmt, SymbolTable table) {
        var conditionType = getExprType(ifStmt.getChild(0));

        if (!conditionIsBoolean(conditionType)) {
            addReport(Report.newError(Stage.SEMANTIC, ifStmt.getLine(), ifStmt.getColumn(),
                    "Condition expression in 'if' statement must be boolean.", null));
        }
        return null;
    }

    private Void visitWhileStmt(JmmNode whileStmt, SymbolTable table) {
        var conditionType = getExprType(whileStmt.getChild(0));

        if (!conditionIsBoolean(conditionType)) {
            addReport(Report.newError(Stage.SEMANTIC, whileStmt.getLine(), whileStmt.getColumn(),
                    "Condition expression in 'while' statement must be boolean.", null));
        }
        return null;
    }

    private boolean conditionIsBoolean(Type conditionType) {
        return conditionType.getName().equals("boolean") && !conditionType.isArray();
    }

    private Type getExprType(JmmNode expr) {
        switch (expr.getKind()) {
            case "IntegerLiteral":
                return new Type("int", false);
            case "TrueExpr":
            case "FalseExpr":
                return new Type("boolean", false);
            case "IdentifierExpr":
                var name = expr.get("name");
                var type = getVariableType(name);
                return type != null ? type : new Type("invalid", false);
            case "BinaryExpr":
                var operator = expr.get("op");
                if (operator.equals("&&") || operator.equals("<")) {
                    return new Type("boolean", false);
                }
                return new Type("int", false);
            case "MethodCallExpr":
            case "LocalMethodCallExpr":
                var methodName = expr.getKind().equals("LocalMethodCallExpr") ? expr.get("name") : expr.get("methodName");
                if (table.getMethods().contains(methodName)) {
                    return table.getReturnType(methodName);
                }
                return new Type("undefined", false);
            case "NewClassExpr":
                return new Type(expr.get("name"), false);
            case "NewArrayExpr":
                return new Type("int", true);
            case "ArrayAccessExpr":
                return new Type("int", false);
            case "ThisExpr":
                return new Type(table.getClassName(), false);
            default:
                return new Type("invalid", false);
        }
    }

    private Type getVariableType(String name) {
        var localVar = table.getLocalVariables(currentMethod).stream()
                .filter(var -> var.getName().equals(name)).findFirst();
        if (localVar.isPresent()) return localVar.get().getType();

        var paramVar = table.getParameters(currentMethod).stream()
                .filter(param -> param.getName().equals(name)).findFirst();
        if (paramVar.isPresent()) return paramVar.get().getType();

        var fieldVar = table.getFields().stream()
                .filter(field -> field.getName().equals(name)).findFirst();
        return fieldVar.map(Symbol::getType).orElse(null);
    }

    private boolean isAssignable(Type target, Type source) {
        if (target.equals(source)) return true;
        String superClass = source.getName();
        while ((superClass = getSuperClassName(superClass)) != null) {
            if (superClass.equals(target.getName())) {
                return true;
            }
        }
        return false;
    }

    private String getSuperClassName(String className) {
        if (className.equals(table.getClassName())) return table.getSuper();
        return null;
    }
}