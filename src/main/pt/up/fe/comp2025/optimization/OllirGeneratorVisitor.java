package pt.up.fe.comp2025.optimization;

import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.analysis.table.Type;
import pt.up.fe.comp.jmm.ast.AJmmVisitor;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp2025.ast.TypeUtils;
import pt.up.fe.comp2025.ast.Kind;


import java.util.stream.Collectors;
import java.util.function.BiFunction;


import static pt.up.fe.comp2025.ast.Kind.*;

/**
 * Generates OLLIR code from JmmNodes that are not expressions.
 */
public class OllirGeneratorVisitor extends AJmmVisitor<Void, String> {

    private static final String SPACE = " ";
    private static final String ASSIGN = ":=";
    private final String END_STMT = ";\n";
    private final String NL = "\n";
    private final String L_BRACKET = " {\n";
    private final String R_BRACKET = "}\n";


    private final SymbolTable table;

    private final TypeUtils types;
    private final OptUtils ollirTypes;


    private final OllirExprGeneratorVisitor exprVisitor;

    private final java.util.Map<String, java.util.function.Function<JmmNode, String>> visitors = new java.util.HashMap<>();


    public OllirGeneratorVisitor(SymbolTable table) {
        this.table = table;
        this.types = new TypeUtils(table);
        this.ollirTypes = new OptUtils(types);
        exprVisitor = new OllirExprGeneratorVisitor(table);
    }


    @Override
    protected void buildVisitor() {

        addVisit(CLASS_DECL.getNodeName(), this::visitClass);
        addVisit(PROGRAM.getNodeName(), this::visitProgram);
        addVisit(METHOD_DECL.getNodeName(), this::visitMethodDecl);
        addVisit(PARAM_DECL.getNodeName(), this::visitParam);
        addVisit(RETURN_STMT.getNodeName(), this::visitReturn);
        addVisit(ASSIGN_STMT.getNodeName(), this::visitAssignStmt);
        addVisit(IMPORT_DECL.getNodeName(), this::visitImportDecl);
        addVisit(PARAM_LIST.getNodeName(), this::visitParamList);
        addVisit(FIELD_DECL.getNodeName(), this::visitFieldDecl);
        addVisit(IF_STMT.getNodeName(), this::visitIfStmt);
        addVisit(WHILE_STMT.getNodeName(), this::visitWhileStmt);
        addVisit(ARRAY_ASSIGN_STMT.getNodeName(), this::visitArrayAssignStmt);
        addVisit(IMPORT_DECL.getNodeName(), (node, unused) -> "");
        addVisit(PARAM_LIST.getNodeName(), (node, unused) -> node.getChildren().stream()
                .map(this::visit)
                .collect(Collectors.joining(",")));
        setDefaultVisit(this::defaultVisit);
    }


    public String visitAssignStmt(JmmNode node, Void unused) {
        StringBuilder code = new StringBuilder();

        if (node.getNumChildren() < 2) {
            System.out.println("Erro: AssignStmt com menos de 2 filhos -> " + node);
            return "";
        }

        JmmNode left = node.getChild(0);
        JmmNode right = node.getChild(1);

        OllirExprResult rhs = exprVisitor.visit(right);

        String leftCode;
        if (left.getKind().equals("ArrayAccessExpr")) {
            var arrayExpr = exprVisitor.visit(left.getChild(0));
            var indexExpr = exprVisitor.visit(left.getChild(1));

            code.append(arrayExpr.getComputation());
            code.append(indexExpr.getComputation());

            leftCode = arrayExpr.getCode() + "[" + indexExpr.getCode() + "].i32";
        } else if (left.getKind().equals("Identifier")) {
            leftCode = left.get("name") + ollirTypes.toOllirType(types.getExprType(left, table));
        } else {
            // Erro de tipo que ainda não estás a tratar
            System.out.println("AssignStmt: Tipo inesperado em lhs: " + left.getKind());
            return "";
        }

        code.append(rhs.getComputation());

        String typeString = ollirTypes.toOllirType(types.getExprType(left, table));

        code.append(leftCode)
                .append(SPACE)
                .append(ASSIGN).append(typeString).append(SPACE)
                .append(rhs.getCode())
                .append(END_STMT);

        return code.toString();
    }



    private String visitReturn(JmmNode node, Void unused) {
        StringBuilder code = new StringBuilder();

        var expr = node.getNumChildren() > 0 ? exprVisitor.visit(node.getChild(0)) : OllirExprResult.EMPTY;

        Type retType;
        if (node.getAncestor(METHOD_DECL.getNodeName()).isPresent()) {
            var methodNode = node.getAncestor(METHOD_DECL.getNodeName()).get();
            retType = types.getExprType(methodNode.getChild(0), table);
        } else {
            retType = TypeUtils.newVoidType();
        }

        code.append(expr.getComputation());
        code.append("ret").append(ollirTypes.toOllirType(retType)).append(SPACE);

        if (!expr.getCode().isEmpty()) {
            code.append(expr.getCode());
        } else {
            // Se for void
            code.append(".V");
        }

        code.append(END_STMT);

        return code.toString();
    }




    private String visitParam(JmmNode node, Void unused) {
        var id = node.get("name");
        var type = types.getExprType(node.getChild(0), table);
        return id + ollirTypes.toOllirType(type);
    }



    private String visitMethodDecl(JmmNode node, Void unused) {
        StringBuilder code = new StringBuilder(".method ");

        boolean isPublic = node.getBoolean("isPublic", false);
        if (isPublic) {
            code.append("public ");
        }

        boolean isStatic = node.getBoolean("isStatic", false);
        if (isStatic) {
            code.append("static ");
        }

        // method name
        var name = node.get("name");
        code.append(name);

        // parameters
        var paramList = node.getChild(1);
        var params = paramList.getChildren();
        String paramsCode = params.stream()
                .map(this::visit)
                .collect(Collectors.joining(", "));
        code.append("(").append(paramsCode).append(")");

        // return type
        var typeNode = node.getChild(0);
        var returnType = types.getExprType(typeNode, table);
        var returnTypeCode = ollirTypes.toOllirType(returnType);
        code.append(returnTypeCode);

        // body
        code.append(L_BRACKET);

        // Visit all statement children
        var bodyCode = node.getChildren(STMT).stream()
                .map(this::visit)
                .collect(Collectors.joining(""));

        code.append(bodyCode);

        code.append(R_BRACKET).append(NL);

        return code.toString();
    }



    private String visitClass(JmmNode node, Void unused) {
        StringBuilder code = new StringBuilder();

        code.append(NL);
        code.append(table.getClassName());

        if (table.getSuper() != null) {
            code.append(" extends ").append(table.getSuper());
        }

        code.append(L_BRACKET);
        code.append(NL);

        for (var field : node.getChildren(FIELD_DECL)) {
            code.append(visit(field));
        }

        code.append(NL);

        code.append(buildConstructor());
        code.append(NL);

        for (var method : node.getChildren(METHOD_DECL)) {
            code.append(visit(method));
        }

        code.append(R_BRACKET);

        return code.toString();
    }


    private String buildConstructor() {

        return """
                .construct %s().V {
                    invokespecial(this, "<init>").V;
                }
                """.formatted(table.getClassName());
    }


    private String visitProgram(JmmNode node, Void unused) {
        StringBuilder code = new StringBuilder();

        for (var importDecl : node.getChildren(Kind.IMPORT_DECL)) {
            code.append(visit(importDecl));
        }

        code.append(visit(node.getChildren(Kind.CLASS_DECL).get(0)));

        return code.toString();
    }


    /**
     * Default visitor. Visits every child node and return an empty string.
     *
     * @param node
     * @param unused
     * @return
     */
    private String defaultVisit(JmmNode node, Void unused) {

        for (var child : node.getChildren()) {
            visit(child);
        }

        return "";
    }

    private String visitImportDecl(JmmNode node, Void unused) {
        return "";
    }

    private String visitParamList(JmmNode node, Void unused) {
        return node.getChildren(PARAM_DECL).stream()
                .map(this::visit)
                .collect(Collectors.joining(", "));
    }

    private String visitFieldDecl(JmmNode node, Void unused) {
        var typeCode = ollirTypes.toOllirType(node.getChild(0));
        var id = node.get("name");

        return "field " + id + typeCode + ";" + NL;
    }

    private String visitIfStmt(JmmNode node, Void unused) {
        var condition = exprVisitor.visit(node.getChild(0));

        String thenLabel = ollirTypes.nextTemp("then");
        String endLabel = ollirTypes.nextTemp("endif");

        StringBuilder code = new StringBuilder();
        code.append(condition.getComputation());
        code.append("if (").append(condition.getCode()).append(") goto ").append(thenLabel).append(";\n");

        // Else block
        for (var stmt : node.getChildren("elseStmt")) {
            code.append(visit(stmt));
        }
        code.append("goto ").append(endLabel).append(";\n");

        code.append(thenLabel).append(":\n");
        for (var stmt : node.getChildren("thenStmt")) {
            code.append(visit(stmt));
        }
        code.append(endLabel).append(":\n");

        return code.toString();
    }


    private String visitWhileStmt(JmmNode node, Void unused) {
        String loopStart = ollirTypes.nextTemp("loopStart");
        String loopEnd = ollirTypes.nextTemp("loopEnd");

        var condition = exprVisitor.visit(node.getChild(0));

        StringBuilder code = new StringBuilder();
        code.append(loopStart).append(":\n");
        code.append(condition.getComputation());
        code.append("if (").append(condition.getCode()).append(") goto ").append(loopEnd).append(";\n");

        for (var stmt : node.getChildren("whileBody")) {
            code.append(visit(stmt));
        }

        code.append("goto ").append(loopStart).append(";\n");
        code.append(loopEnd).append(":\n");

        return code.toString();
    }


    private String visitArrayAssignStmt(JmmNode node, Void unused) {
        var arrayName = node.get("name");
        var indexExpr = exprVisitor.visit(node.getChild(0));
        var valueExpr = exprVisitor.visit(node.getChild(1));

        StringBuilder code = new StringBuilder();
        code.append(indexExpr.getComputation());
        code.append(valueExpr.getComputation());

        String id = arrayName + "["
                + indexExpr.getCode()
                + "].i32";

        code.append(id).append(SPACE)
                .append(ASSIGN).append(".i32").append(SPACE)
                .append(valueExpr.getCode()).append(END_STMT);

        return code.toString();
    }

}
