package pt.up.fe.comp2025.ast;

import pt.up.fe.comp.jmm.analysis.table.Symbol;
import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.analysis.table.Type;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp2025.symboltable.JmmSymbolTable;

/**
 * Utility methods regarding types.
 */
public class TypeUtils {
    private String currentMethod;



    private final JmmSymbolTable table;

    public TypeUtils(SymbolTable table) {
        this.table = (JmmSymbolTable) table;
    }

    public static Type newIntType() {
        return new Type("int", false);
    }

    public static Type convertType(JmmNode node) {
        switch (node.getKind()) {
            case "IntType":
                return new Type("int", false);
            case "BooleanType":
                return new Type("boolean", false);
            case "IntArrayType":
                return new Type("int", true);
            case "ClassType":
                return new Type(node.get("name"), false);
            case "ObjectArrayType":
                return new Type(node.get("name"), true);
            case "VoidType":
                return new Type("void", false);
            case "VarargType":
                return new Type("int...", true);
            default:
                throw new RuntimeException("Unknown type kind: " + node.getKind());
        }
    }


    /**
     * Gets the {@link Type} of an arbitrary expression.
     *
     * @param expr
     * @return
     */
    public Type getExprType(JmmNode expr, SymbolTable table) {
        switch (expr.getKind()) {
            case "IntegerLiteral":
                return new Type("int", false);

            case "TrueExpr":
            case "FalseExpr":
                return new Type("boolean", false);

            case "IdentifierExpr":
                String varName = expr.get("name");
                Type varType = getVariableType(varName, table);
                return varType != null ? varType : new Type("invalid", false);

            case "BinaryExpr":
                String operator = expr.get("op");
                if (operator.equals("&&") || operator.equals("<"))
                    return new Type("boolean", false);
                else
                    return new Type("int", false);

            case "MethodCallExpr":
            case "LocalMethodCallExpr":
                return handleMethodCall(expr, table);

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

    private Type handleMethodCall(JmmNode methodCallExpr, SymbolTable table) {
        String methodName = methodCallExpr.getKind().equals("LocalMethodCallExpr") ?
                methodCallExpr.get("name") : methodCallExpr.get("methodName");

        if (table.getMethods().contains(methodName)) {
            return table.getReturnType(methodName);
        } else {
            // Method assumed from extended class
            return new Type("undefined", false);
        }
    }

    private Type getVariableType(String name, SymbolTable table) {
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

    public static Type newVoidType() {
        return new Type("void", false);
    }

}
