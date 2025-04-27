package pt.up.fe.comp2025.optimization;

import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.analysis.table.Type;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.ast.PreorderJmmVisitor;
import pt.up.fe.comp2025.ast.TypeUtils;

import java.util.stream.Collectors;

import static pt.up.fe.comp2025.ast.Kind.*;

/**
 * Generates OLLIR code from JmmNodes that are expressions.
 */
public class OllirExprGeneratorVisitor extends PreorderJmmVisitor<Void, OllirExprResult> {

    private static final String SPACE = " ";
    private static final String ASSIGN = ":=";
    private final String END_STMT = ";\n";

    private final SymbolTable table;

    private final TypeUtils types;
    private final OptUtils ollirTypes;


    public OllirExprGeneratorVisitor(SymbolTable table) {
        this.table = table;
        this.types = new TypeUtils(table);
        this.ollirTypes = new OptUtils(types);
    }

    private String getOllirOperator(String op) {
        return switch (op) {
            case "+" -> "add";
            case "-" -> "sub";
            case "*" -> "mul";
            case "/" -> "div";
            case "&&" -> "and";
            case "<" -> "lt";
            default -> throw new RuntimeException("Unknown binary operator: " + op);
        };
    }



    @Override
    protected void buildVisitor() {
        addVisit(VAR_REF_EXPR, this::visitVarRef);
        addVisit(BINARY_EXPR, this::visitBinExpr);
        addVisit(INTEGER_LITERAL, this::visitInteger);
        addVisit(TRUE_EXPR, this::visitTrue);
        addVisit(FALSE_EXPR, this::visitFalse);
        addVisit(THIS_EXPR, this::visitThis);
        addVisit(NEW_CLASS_EXPR, this::visitNewClass);
        addVisit(NEW_ARRAY_EXPR, this::visitNewArray);
        addVisit(PAREN_EXPR, this::visitParenExpr);
        addVisit(ARRAY_ACCESS_EXPR, this::visitArrayAccess);
        addVisit(METHOD_CALL_EXPR, this::visitMethodCall);
        addVisit(LOCAL_METHOD_CALL_EXPR, this::visitLocalMethodCall);
        addVisit(LENGTH_EXPR, this::visitLength);
        setDefaultVisit(this::defaultVisit);
    }


    private OllirExprResult visitInteger(JmmNode node, Void unused) {
        var intType = TypeUtils.newIntType();
        String ollirIntType = ollirTypes.toOllirType(intType);
        String code = node.get("value") + ollirIntType;
        return new OllirExprResult(code);
    }


    private OllirExprResult visitBinExpr(JmmNode node, Void unused) {

        var lhs = visit(node.getChild(0));
        var rhs = visit(node.getChild(1));

        StringBuilder computation = new StringBuilder();

        // code to compute the children
        computation.append(lhs.getComputation());
        computation.append(rhs.getComputation());

        // code to compute self
        Type resType = types.getExprType(node, table);
        String resOllirType = ollirTypes.toOllirType(resType);
        String code = ollirTypes.nextTemp() + resOllirType;

        computation.append(code).append(SPACE)
                .append(ASSIGN).append(resOllirType).append(SPACE)
                .append(lhs.getCode()).append(SPACE);

        Type type = types.getExprType(node, table);
        computation.append(getOllirOperator(node.get("op"))).append(ollirTypes.toOllirType(type)).append(SPACE)
                .append(rhs.getCode()).append(END_STMT);

        return new OllirExprResult(code, computation);
    }


    private OllirExprResult visitVarRef(JmmNode node, Void unused) {

        var id = node.get("name");
        Type type = types.getExprType(node, table);
        String ollirType = ollirTypes.toOllirType(type);

        String code = id + ollirType;

        return new OllirExprResult(code);
    }

    /**
     * Default visitor. Visits every child node and return an empty result.
     *
     * @param node
     * @param unused
     * @return
     */
    private OllirExprResult defaultVisit(JmmNode node, Void unused) {

        for (var child : node.getChildren()) {
            visit(child);
        }

        return OllirExprResult.EMPTY;
    }
    private OllirExprResult visitTrue(JmmNode node, Void unused) {
        return new OllirExprResult("1.bool");
    }

    private OllirExprResult visitFalse(JmmNode node, Void unused) {
        return new OllirExprResult("0.bool");
    }

    private OllirExprResult visitThis(JmmNode node, Void unused) {
        return new OllirExprResult("this." + ollirTypes.toOllirType(new Type(table.getClassName(), false)));
    }

    private OllirExprResult visitNewClass(JmmNode node, Void unused) {
        var className = node.get("name");
        return new OllirExprResult("new(" + className + ")." + className);
    }

    private OllirExprResult visitNewArray(JmmNode node, Void unused) {
        var sizeExpr = visit(node.getChild(0));

        StringBuilder computation = new StringBuilder();
        computation.append(sizeExpr.getComputation());

        var code = "new(array, " + sizeExpr.getCode() + ").array.i32";

        return new OllirExprResult(code, computation);
    }

    private OllirExprResult visitParenExpr(JmmNode node, Void unused) {
        return visit(node.getChild(0));
    }

    private OllirExprResult visitArrayAccess(JmmNode node, Void unused) {
        var arrayExpr = visit(node.getChild(0));
        var indexExpr = visit(node.getChild(1));

        StringBuilder computation = new StringBuilder();
        computation.append(arrayExpr.getComputation());
        computation.append(indexExpr.getComputation());

        var code = arrayExpr.getCode() + "[" + indexExpr.getCode() + "].i32";

        return new OllirExprResult(code, computation);
    }

    private OllirExprResult visitMethodCall(JmmNode node, Void unused) {
        var object = visit(node.getChild(0));
        var methodName = node.get("methodName");

        var args = node.getChildren().subList(1, node.getNumChildren()).stream()
                .map(this::visit)
                .toList();

        StringBuilder computation = new StringBuilder();
        computation.append(object.getComputation());
        args.forEach(arg -> computation.append(arg.getComputation()));

        String argsCode = args.stream()
                .map(OllirExprResult::getCode)
                .collect(Collectors.joining(", "));

        Type retType = types.getExprType(node, table);
        String retOllirType = ollirTypes.toOllirType(retType);

        var code = object.getCode() + "." + methodName + "(" + argsCode + ")" + retOllirType;

        return new OllirExprResult(code, computation);
    }

    private OllirExprResult visitLocalMethodCall(JmmNode node, Void unused) {
        var methodName = node.get("name");

        var args = node.getChildren().stream()
                .map(this::visit)
                .toList();

        StringBuilder computation = new StringBuilder();
        args.forEach(arg -> computation.append(arg.getComputation()));

        String argsCode = args.stream()
                .map(OllirExprResult::getCode)
                .collect(Collectors.joining(", "));

        Type retType = types.getExprType(node, table);
        String retOllirType = ollirTypes.toOllirType(retType);

        var code = "invokestatic(this, \"" + methodName + "\")" + retOllirType;

        if (!argsCode.isEmpty()) {
            code = "invokestatic(this, \"" + methodName + "\", " + argsCode + ")" + retOllirType;
        }

        return new OllirExprResult(code, computation);
    }

    private OllirExprResult visitLength(JmmNode node, Void unused) {
        var arrayExpr = visit(node.getChild(0));

        StringBuilder computation = new StringBuilder();
        computation.append(arrayExpr.getComputation());

        var code = "arraylength(" + arrayExpr.getCode() + ").i32";

        return new OllirExprResult(code, computation);
    }

}
