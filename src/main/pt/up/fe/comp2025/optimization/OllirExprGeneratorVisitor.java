package pt.up.fe.comp2025.optimization;

import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.analysis.table.Type;
import pt.up.fe.comp.jmm.ast.AJmmVisitor;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp2025.ast.Kind;
import pt.up.fe.comp2025.ast.TypeUtils;

import java.util.stream.Collectors;

import static pt.up.fe.comp2025.ast.Kind.*;

public class OllirExprGeneratorVisitor extends AJmmVisitor<Void, OllirExprResult> {

    private final SymbolTable table;
    private final TypeUtils types;
    private final OptUtils ollirTypes;
    private int tempVarCounter = 0;

    public OllirExprGeneratorVisitor(SymbolTable table) {
        this.table = table;
        this.types = new TypeUtils(table);
        this.ollirTypes = new OptUtils(types);
        buildVisitor();
    }

    @Override
    protected void buildVisitor() {
        // Literals
        addVisit(INTEGER_LITERAL.getNodeName(), this::visitIntLiteral);
        addVisit(TRUE_EXPR.getNodeName(), this::visitTrueExpr);
        addVisit(FALSE_EXPR.getNodeName(), this::visitFalseExpr);

        // Variables
        addVisit(IDENTIFIER_EXPR.getNodeName(), this::visitIdentifier);
        addVisit(THIS_EXPR.getNodeName(), this::visitThis);

        // Operations
        addVisit(BINARY_EXPR.getNodeName(), this::visitBinaryExpr);
        addVisit(ARRAY_ACCESS_EXPR.getNodeName(), this::visitArrayAccess);

        // Invocations
        addVisit(METHOD_CALL_EXPR.getNodeName(), this::visitMethodCall);
        addVisit(LOCAL_METHOD_CALL_EXPR.getNodeName(), this::visitLocalMethodCall);

        // New objects
        addVisit(NEW_CLASS_EXPR.getNodeName(), this::visitNewClass);
        addVisit(NEW_ARRAY_EXPR.getNodeName(), this::visitNewArray);
        addVisit(NEW_OBJECT_ARRAY_EXPR.getNodeName(), this::visitNewObjectArray);

        // Other
        addVisit(LENGTH_EXPR.getNodeName(), this::visitLength);

        setDefaultVisit((node, unused) -> new OllirExprResult("", "INVALID"));
    }

    private OllirExprResult visitIntLiteral(JmmNode node, Void unused) {
        String value = node.get("value");
        return new OllirExprResult("", value + ".i32");
    }

    private OllirExprResult visitTrueExpr(JmmNode node, Void unused) {
        return new OllirExprResult("", "1.bool");
    }

    private OllirExprResult visitFalseExpr(JmmNode node, Void unused) {
        return new OllirExprResult("", "0.bool");
    }

    private OllirExprResult visitIdentifier(JmmNode node, Void unused) {
        String name = node.get("name");

        // Check if this is a class field
        boolean isField = table.getFields().stream()
                .anyMatch(field -> field.getName().equals(name));

        Type varType = getVariableType(name);
        String suffix = ollirTypes.toOllirType(varType);

        if (isField) {
            // For fields, we need to generate a getfield
            String tempVar = generateTempVar();
            String classType = table.getClassName() + suffix;
            String computation = tempVar + suffix + " :=." + varType.getName() + " getfield(this, " + name + suffix + ")."+varType.getName() + ";\n";
            return new OllirExprResult(computation, tempVar + suffix);
        } else {
            // For local variables, just return the name
            return new OllirExprResult("", name + suffix);
        }
    }

    private Type getVariableType(String name) {
        // Try to find in all possible scopes
        for (String method : table.getMethods()) {
            // Check in parameters
            var param = table.getParameters(method).stream()
                    .filter(p -> p.getName().equals(name))
                    .findFirst();
            if (param.isPresent()) {
                return param.get().getType();
            }

            // Check in local variables
            var local = table.getLocalVariables(method).stream()
                    .filter(l -> l.getName().equals(name))
                    .findFirst();
            if (local.isPresent()) {
                return local.get().getType();
            }
        }

        // Check in fields
        var field = table.getFields().stream()
                .filter(f -> f.getName().equals(name))
                .findFirst();

        return field.map(f -> f.getType()).orElse(new Type("int", false)); // Default to int if not found
    }

    private OllirExprResult visitThis(JmmNode node, Void unused) {
        String className = table.getClassName();
        return new OllirExprResult("", "this." + className);
    }

    private OllirExprResult visitBinaryExpr(JmmNode node, Void unused) {
        String op = node.get("op");
        JmmNode left = node.getChildren().get(0);
        JmmNode right = node.getChildren().get(1);

        OllirExprResult leftResult = visit(left);
        OllirExprResult rightResult = visit(right);

        String tempVar = generateTempVar();
        String resultType = getBinaryExprType(op);
        String computation = leftResult.getComputation() + rightResult.getComputation();

        computation += tempVar + "." + resultType + " :=." + resultType + " " +
                leftResult.getCode() + " " + getOllirOp(op) + "." + resultType + " " +
                rightResult.getCode() + ";\n";

        return new OllirExprResult(computation, tempVar + "." + resultType);
    }

    private String getBinaryExprType(String op) {
        if (op.equals("&&") || op.equals("<")) {
            return "bool";
        } else {
            return "i32";
        }
    }

    private String getOllirOp(String op) {
        switch (op) {
            case "+": return "+";
            case "-": return "-";
            case "*": return "*";
            case "/": return "/";
            case "&&": return "&&";
            case "<": return "<";
            default: return "??";
        }
    }

    private OllirExprResult visitArrayAccess(JmmNode node, Void unused) {
        JmmNode arrayExpr = node.getChildren().get(0);
        JmmNode indexExpr = node.getChildren().get(1);

        OllirExprResult arrayResult = visit(arrayExpr);
        OllirExprResult indexResult = visit(indexExpr);

        String tempVar = generateTempVar();
        String computation = arrayResult.getComputation() + indexResult.getComputation();
        computation += tempVar + ".i32 :=.i32 " + arrayResult.getCode() + "[" + indexResult.getCode() + "].i32;\n";

        return new OllirExprResult(computation, tempVar + ".i32");
    }

    private OllirExprResult visitMethodCall(JmmNode node, Void unused) {
        JmmNode targetExpr = node.getChildren().get(0);
        String methodName = node.get("methodName");

        OllirExprResult targetResult = visit(targetExpr);
        StringBuilder computation = new StringBuilder(targetResult.getComputation());

        // Process arguments
        StringBuilder args = new StringBuilder();
        StringBuilder argComputations = new StringBuilder();

        for (int i = 1; i < node.getNumChildren(); i++) {
            JmmNode arg = node.getChildren().get(i);
            OllirExprResult argResult = visit(arg);

            argComputations.append(argResult.getComputation());

            if (i > 1) args.append(", ");
            args.append(argResult.getCode());
        }

        computation.append(argComputations);

        // Determine return type
        Type returnType = new Type("undefined", false);
        if (table.getMethods().contains(methodName)) {
            returnType = table.getReturnType(methodName);
        }

        String returnTypeSuffix = ollirTypes.toOllirType(returnType);
        String targetType = targetResult.getCode().substring(targetResult.getCode().lastIndexOf('.') + 1);

        // If the target is a library class (not this class or its superclass)
        String invokeType = "invokevirtual";
        if (!targetType.equals(table.getClassName()) &&
                (table.getSuper() == null || !targetType.equals(table.getSuper()))) {
            invokeType = "invokestatic";
        }

        String tempVar = generateTempVar();
        computation.append(tempVar).append(returnTypeSuffix)
                .append(" :=").append(returnTypeSuffix).append(" ")
                .append(invokeType).append("(")
                .append(targetResult.getCode()).append(", \"")
                .append(methodName).append("\"");

        if (args.length() > 0) {
            computation.append(", ").append(args);
        }

        computation.append(")").append(returnTypeSuffix).append(";\n");

        return new OllirExprResult(computation.toString(), tempVar + returnTypeSuffix);
    }

    private OllirExprResult visitLocalMethodCall(JmmNode node, Void unused) {
        String methodName = node.get("name");
        StringBuilder computation = new StringBuilder();

        // Process arguments
        StringBuilder args = new StringBuilder();
        StringBuilder argComputations = new StringBuilder();

        for (int i = 0; i < node.getNumChildren(); i++) {
            JmmNode arg = node.getChildren().get(i);
            OllirExprResult argResult = visit(arg);

            argComputations.append(argResult.getComputation());

            if (i > 0) args.append(", ");
            args.append(argResult.getCode());
        }

        computation.append(argComputations);

        // Determine return type
        Type returnType = table.getReturnType(methodName);
        String returnTypeSuffix = ollirTypes.toOllirType(returnType);

        String tempVar = generateTempVar();
        computation.append(tempVar).append(returnTypeSuffix)
                .append(" :=").append(returnTypeSuffix).append(" ")
                .append("invokevirtual(this, \"")
                .append(methodName).append("\"");

        if (args.length() > 0) {
            computation.append(", ").append(args);
        }

        computation.append(")").append(returnTypeSuffix).append(";\n");

        return new OllirExprResult(computation.toString(), tempVar + returnTypeSuffix);
    }

    private OllirExprResult visitNewClass(JmmNode node, Void unused) {
        String className = node.get("name");
        String tempVar = generateTempVar();

        String computation = tempVar + "." + className + " :=." + className + " new(" + className + ")." + className + ";\n";
        computation += tempVar + "." + className + " :=." + className + " invokespecial(" + tempVar + "." + className + ", \"<init>\").V;\n";

        return new OllirExprResult(computation, tempVar + "." + className);
    }

    private OllirExprResult visitNewArray(JmmNode node, Void unused) {
        JmmNode sizeExpr = node.getChildren().get(0);
        OllirExprResult sizeResult = visit(sizeExpr);

        String tempVar = generateTempVar();
        String computation = sizeResult.getComputation();
        computation += tempVar + ".array.i32 :=.array.i32 new(array, " + sizeResult.getCode() + ").array.i32;\n";

        return new OllirExprResult(computation, tempVar + ".array.i32");
    }

    private OllirExprResult visitNewObjectArray(JmmNode node, Void unused) {
        JmmNode sizeExpr = node.getChildren().get(0);
        String className = node.get("name");

        OllirExprResult sizeResult = visit(sizeExpr);

        String tempVar = generateTempVar();
        String computation = sizeResult.getComputation();
        computation += tempVar + ".array." + className + " :=.array." + className + " new(array, " + sizeResult.getCode() + ").array." + className + ";\n";

        return new OllirExprResult(computation, tempVar + ".array." + className);
    }

    private OllirExprResult visitLength(JmmNode node, Void unused) {
        JmmNode arrayExpr = node.getChildren().get(0);
        OllirExprResult arrayResult = visit(arrayExpr);

        String tempVar = generateTempVar();
        String computation = arrayResult.getComputation();
        computation += tempVar + ".i32 :=.i32 arraylength(" + arrayResult.getCode() + ").i32;\n";

        return new OllirExprResult(computation, tempVar + ".i32");
    }

    private String generateTempVar() {
        return "t" + (tempVarCounter++);
    }
}