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

import java.util.List;
import java.util.stream.Collectors;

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
        this.table = table; // store the symbol table for use in checks
        super.visit(node, table);
        return null;
    }

    private Void visitMethodDecl(JmmNode method, SymbolTable table) {
        currentMethod = method.get("name");
        return null;
    }

    private Void visitReturnStmt(JmmNode returnStmt, SymbolTable table) {
        SpecsCheck.checkNotNull(currentMethod, () -> "Expected current method to be set");
        Type methodReturnType = table.getReturnType(currentMethod);
        if (returnStmt.getChildren().isEmpty()) {
            if (!methodReturnType.getName().equals("void")) {
                addReport(Report.newError(Stage.SEMANTIC, returnStmt.getLine(), returnStmt.getColumn(),
                        String.format("Return type mismatch: expected '%s', got void.", methodReturnType), null));
            }
        } else {
            Type exprType = getExprType(returnStmt.getChild(0));
            if (!isAssignable(methodReturnType, exprType)) {
                addReport(Report.newError(Stage.SEMANTIC, returnStmt.getLine(), returnStmt.getColumn(),
                        String.format("Return type mismatch: expected '%s', got '%s'.", methodReturnType, exprType), null));
            }
        }
        return null;
    }

    private Void visitAssignStmt(JmmNode assignStmt, SymbolTable table) {
        SpecsCheck.checkNotNull(currentMethod, () -> "Expected current method to be set");
        String varName = assignStmt.get("name");
        Type varType = getVariableType(varName);
        if (varType == null) {
            addReport(Report.newError(Stage.SEMANTIC, assignStmt.getLine(), assignStmt.getColumn(),
                    String.format("Variable '%s' is not declared.", varName), null));
            return null;
        }
        Type exprType = getExprType(assignStmt.getChild(0));
        if (!isAssignable(varType, exprType)) {
            addReport(Report.newError(Stage.SEMANTIC, assignStmt.getLine(), assignStmt.getColumn(),
                    String.format("Type mismatch: cannot assign '%s' to '%s'.", exprType, varType), null));
        }
        return null;
    }

    private Void visitIfStmt(JmmNode ifStmt, SymbolTable table) {
        Type conditionType = getExprType(ifStmt.getChild(0));
        if (!conditionIsBoolean(conditionType)) {
            addReport(Report.newError(Stage.SEMANTIC, ifStmt.getLine(), ifStmt.getColumn(),
                    "Condition expression in 'if' statement must be boolean.", null));
        }
        return null;
    }

    private Void visitWhileStmt(JmmNode whileStmt, SymbolTable table) {
        Type conditionType = getExprType(whileStmt.getChild(0));
        if (!conditionIsBoolean(conditionType)) {
            addReport(Report.newError(Stage.SEMANTIC, whileStmt.getLine(), whileStmt.getColumn(),
                    "Condition expression in 'while' statement must be boolean.", null));
        }
        return null;
    }

    private boolean conditionIsBoolean(Type type) {
        return type.getName().equals("boolean") && !type.isArray();
    }

    /**
     * Infer the type of an expression.
     */
    private Type getExprType(JmmNode expr) {
        switch (expr.getKind()) {
            case "IntegerLiteral":
                return new Type("int", false);
            case "TrueExpr":
            case "FalseExpr":
                return new Type("boolean", false);
            case "IdentifierExpr":
                String name = expr.get("name");
                Type varType = getVariableType(name);
                return varType != null ? varType : new Type("invalid", false);
            case "BinaryExpr": {
                String operator = expr.get("op");
                Type left = getExprType(expr.getChild(0));
                Type right = getExprType(expr.getChild(1));
                if (operator.equals("+") || operator.equals("-") || operator.equals("*") || operator.equals("/")) {
                    if (!left.getName().equals("int") || left.isArray() ||
                            !right.getName().equals("int") || right.isArray()) {
                        addReport(Report.newError(Stage.SEMANTIC, expr.getLine(), expr.getColumn(),
                                "Arithmetic operations require int operands.", null));
                        return new Type("invalid", false);
                    }
                    return new Type("int", false);
                } else if (operator.equals("<") || operator.equals(">") ||
                        operator.equals("<=") || operator.equals(">=")) {
                    if (!left.getName().equals("int") || left.isArray() ||
                            !right.getName().equals("int") || right.isArray()) {
                        addReport(Report.newError(Stage.SEMANTIC, expr.getLine(), expr.getColumn(),
                                "Relational operations require int operands.", null));
                        return new Type("invalid", false);
                    }
                    return new Type("boolean", false);
                } else if (operator.equals("&&") || operator.equals("||")) {
                    if (!left.getName().equals("boolean") || left.isArray() ||
                            !right.getName().equals("boolean") || right.isArray()) {
                        addReport(Report.newError(Stage.SEMANTIC, expr.getLine(), expr.getColumn(),
                                "Logical operations require boolean operands.", null));
                        return new Type("invalid", false);
                    }
                    return new Type("boolean", false);
                } else if (operator.equals("==") || operator.equals("!=")) {
                    if (!left.equals(right)) {
                        addReport(Report.newError(Stage.SEMANTIC, expr.getLine(), expr.getColumn(),
                                "Equality operations require operands of the same type.", null));
                        return new Type("invalid", false);
                    }
                    return new Type("boolean", false);
                } else {
                    return new Type("invalid", false);
                }
            }
            case "MethodCallExpr":
            case "LocalMethodCallExpr": {
                boolean isLocal = expr.getKind().equals("LocalMethodCallExpr");
                String methodName = isLocal ? expr.get("name") : expr.get("methodName");
                if (methodName == null) {
                    addReport(Report.newError(Stage.SEMANTIC, expr.getLine(), expr.getColumn(),
                            "Expected method name in method call node", null));
                    return new Type("invalid", false);
                }
                if (table.getMethods().contains(methodName)) {
                    // If the method is assumed, ignore the arguments.
                    if (table.getReturnType(methodName).getName().equals("undefined")) {
                        return new Type("undefined", false);
                    }
                    List<Symbol> params = table.getParameters(methodName);
                    List<JmmNode> arguments;
                    var argListNodes = expr.getChildren("argList");
                    if (argListNodes.isEmpty()) {
                        arguments = List.of();
                    } else {
                        // The first argList (grammar rule) has expr of the arguments as children
                        arguments = argListNodes.get(0).getChildren();
                    }

                    // Check if this method has varargs
                    boolean isVarargsMethod = params.stream()
                            .anyMatch(param -> param.getType().getName().endsWith("..."));

                    int fixedCount = isVarargsMethod ? params.size() - 1 : params.size();

                    // Check minimum number of arguments (fixed ones)
                    if (arguments.size() < fixedCount) {
                        addReport(Report.newError(Stage.SEMANTIC, expr.getLine(), expr.getColumn(),
                                "Not enough arguments in call to '" + methodName + "', expected at least " + fixedCount + ".", null));
                        return new Type("invalid", false);
                    }

                    // For non-varargs methods, the number must be exact
                    if (!isVarargsMethod && arguments.size() != params.size()) {
                        addReport(Report.newError(Stage.SEMANTIC, expr.getLine(), expr.getColumn(),
                                "Method call argument count mismatch in call to '" + methodName + "', expected " +
                                        params.size() + ", got " + arguments.size() + ".", null));
                        return new Type("invalid", false);
                    }

                    // Check fixed parameters
                    for (int i = 0; i < fixedCount; i++) {
                        Type expectedType = params.get(i).getType();
                        Type argType = getExprType(arguments.get(i));
                        if (!isAssignable(expectedType, argType)) {
                            addReport(Report.newError(Stage.SEMANTIC, expr.getLine(), expr.getColumn(),
                                    "Method call argument type mismatch in call to '" + methodName +
                                            "', parameter " + (i+1) + ".", null));
                            return new Type("invalid", false);
                        }
                    }

                    // Handle varargs arguments if this is a varargs method
                    if (isVarargsMethod) {
                        Type varargsParamType = params.get(params.size()-1).getType();
                        // Get the base type without the "..." suffix
                        String baseTypeName = varargsParamType.getName().replace("...", "");
                        Type baseType = new Type(baseTypeName, false);

                        // Case 1: No arguments for varargs (only fixed ones) - valid
                        if (arguments.size() == fixedCount) {
                            // Ok, varargs array will be empty
                        }
                        // Case 2: Exactly one extra argument
                        else if (arguments.size() == fixedCount + 1) {
                            Type argType = getExprType(arguments.get(fixedCount));

                            // Option A: If the argument is an array compatible with the varargs parameter
                            if (argType.isArray() && baseTypeName.equals(argType.getName())) {
                                // Ok
                            } else {
                                // Option B: Check if the single argument is compatible with the element type
                                if (!isAssignable(baseType, argType)) {
                                    addReport(Report.newError(Stage.SEMANTIC, expr.getLine(), expr.getColumn(),
                                            "Method call vararg type mismatch in call to '" + methodName +
                                                    "', vararg parameter is incompatible.", null));
                                    return new Type("invalid", false);
                                }
                            }
                        }
                        // Case 3: More than one extra argument
                        else {
                            for (int i = fixedCount; i < arguments.size(); i++) {
                                Type argType = getExprType(arguments.get(i));
                                if (!isAssignable(baseType, argType)) {
                                    addReport(Report.newError(Stage.SEMANTIC, expr.getLine(), expr.getColumn(),
                                            "Method call vararg type mismatch in call to '" + methodName +
                                                    "', vararg parameter " + (i+1-fixedCount) + " is incompatible.", null));
                                    return new Type("invalid", false);
                                }
                            }
                        }
                    }

                    return table.getReturnType(methodName);
                } else {
                    if (isLocal && table.getSuper() != null) {
                        return new Type("undefined", false);
                    }
                    return new Type("undefined", false);
                }
            }
            case "NewClassExpr":
                return new Type(expr.get("name"), false);
            case "NewArrayExpr": {
                Type sizeType = getExprType(expr.getChild(0));
                if (!sizeType.getName().equals("int") || sizeType.isArray()) {
                    addReport(Report.newError(Stage.SEMANTIC, expr.getLine(), expr.getColumn(),
                            "Array size expression must be int.", null));
                    return new Type("invalid", false);
                }
                return new Type("int", true);
            }
            case "NewObjectArrayExpr": {
                Type sizeType = getExprType(expr.getChild(0));
                if (!sizeType.getName().equals("int") || sizeType.isArray()) {
                    addReport(Report.newError(Stage.SEMANTIC, expr.getLine(), expr.getColumn(),
                            "Array size expression must be int.", null));
                    return new Type("invalid", false);
                }
                return new Type(expr.get("name"), true);
            }
            case "ArrayAccessExpr": {
                Type arrayType = getExprType(expr.getChild(0));
                Type indexType = getExprType(expr.getChild(1));
                if (!arrayType.isArray()) {
                    addReport(Report.newError(Stage.SEMANTIC, expr.getLine(), expr.getColumn(),
                            "Attempt to index a non-array type: " + arrayType, null));
                    return new Type("invalid", false);
                }
                if (!indexType.getName().equals("int") || indexType.isArray()) {
                    addReport(Report.newError(Stage.SEMANTIC, expr.getLine(), expr.getColumn(),
                            "Array index must be of type int.", null));
                    return new Type("invalid", false);
                }
                // Remove "..." suffix if present when returning the element type
                String elemTypeName = arrayType.getName().replace("...", "");
                return new Type(elemTypeName, false);
            }
            case "ArrayInitExpr": {
                List<JmmNode> elements = expr.getChildren();
                if (elements.isEmpty())
                    return new Type("int", true); // default: assume int[]
                Type firstType = getExprType(elements.get(0));
                for (JmmNode element : elements) {
                    Type elemType = getExprType(element);
                    if (!firstType.equals(elemType)) {
                        addReport(Report.newError(Stage.SEMANTIC, expr.getLine(), expr.getColumn(),
                                "Array literal elements must have the same type.", null));
                        return new Type("invalid", false);
                    }
                }
                return new Type(firstType.getName(), true);
            }
            case "ThisExpr":
                return new Type(table.getClassName(), false);
            default:
                return new Type("invalid", false);
        }
    }

    private Type getVariableType(String name) {
        var local = table.getLocalVariables(currentMethod).stream()
                .filter(v -> v.getName().equals(name))
                .findFirst();
        if (local.isPresent())
            return local.get().getType();
        var param = table.getParameters(currentMethod).stream()
                .filter(p -> p.getName().equals(name))
                .findFirst();
        if (param.isPresent())
            return param.get().getType();
        var field = table.getFields().stream()
                .filter(f -> f.getName().equals(name))
                .findFirst();
        return field.map(Symbol::getType).orElse(null);
    }

    private boolean isAssignable(Type target, Type source) {
        // If source type is "undefined", consider it compatible with any type
        if (source.getName().equals("undefined"))
            return true;

        // Handle varargs type - strip "..." suffix for comparison
        String targetName = target.getName().replace("...", "");
        String sourceName = source.getName().replace("...", "");

        // Create clean types for comparison
        Type cleanTarget = new Type(targetName, target.isArray());
        Type cleanSource = new Type(sourceName, source.isArray());

        if (cleanTarget.equals(cleanSource))
            return true;

        // Allow assignment between external object types:
        if (!isPrimitive(cleanTarget) && !isPrimitive(cleanSource)
                && !cleanTarget.getName().equals(table.getClassName())
                && !cleanSource.getName().equals(table.getClassName())) {
            return true;
        }

        // Check inheritance chain for local classes:
        String superClass = getSuperClassName(cleanSource.getName());
        while (superClass != null) {
            if (superClass.equals(cleanTarget.getName()))
                return true;
            superClass = getSuperClassName(superClass);
        }

        return false;
    }

    private boolean isPrimitive(Type type) {
        String name = type.getName();
        return name.equals("int") || name.equals("boolean") || name.equals("void");
    }

    private String getSuperClassName(String className) {
        if (className.equals(table.getClassName()))
            return table.getSuper();
        return null;
    }
}