package pt.up.fe.comp2025.optimization;

import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.analysis.table.Type;
import pt.up.fe.comp.jmm.ast.AJmmVisitor;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp2025.ast.TypeUtils;

import java.util.stream.Collectors;

import static pt.up.fe.comp2025.ast.Kind.*;

public class OllirGeneratorVisitor extends AJmmVisitor<Void, String> {

    private final SymbolTable table;
    private final TypeUtils types;
    private final OptUtils ollirTypes;
    private final OllirExprGeneratorVisitor exprVisitor;

    public OllirGeneratorVisitor(SymbolTable table) {
        this.table       = table;
        this.types       = new TypeUtils(table);
        this.ollirTypes  = new OptUtils(types);
        this.exprVisitor = new OllirExprGeneratorVisitor(table);
        buildVisitor();
    }

    @Override
    protected void buildVisitor() {
        // Top‐level
        addVisit(PROGRAM.getNodeName(),      this::visitProgram);
        addVisit(CLASS_DECL.getNodeName(),   this::visitClass);

        // Declarations
        addVisit(FIELD_DECL.getNodeName(),   this::visitFieldDecl);
        addVisit(METHOD_DECL.getNodeName(),  this::visitMethodDecl);

        // Statements
        addVisit(RETURN_STMT.getNodeName(),  this::visitReturn);
        addVisit(EXPR_STMT.getNodeName(),    this::visitExprStmt);

        setDefaultVisit((node, unused) -> "");
    }

    private String visitProgram(JmmNode prog, Void unused) {
        return visit(prog.getChildren(CLASS_DECL).get(0));
    }

    private String visitClass(JmmNode cls, Void unused) {
        StringBuilder code = new StringBuilder();

        // Header
        String className = table.getClassName();
        code.append(className);
        if (table.getSuper() != null) {
            code.append(" extends ").append(table.getSuper());
        }
        code.append(" {\n\n");

        // Fields
        for (var f : cls.getChildren(FIELD_DECL)) {
            code.append(visit(f)).append("\n");
        }
        code.append("\n");

        // Default constructor
        code.append(".construct ")
                .append(className).append("().V {\n")
                .append("    invokespecial(this, \"<init>\").V;\n")
                .append("}\n\n");

        // Methods
        for (var m : cls.getChildren(METHOD_DECL)) {
            code.append(visit(m)).append("\n\n");
        }

        code.append("}\n");
        return code.toString();
    }

    private String visitFieldDecl(JmmNode field, Void unused) {
        // Prefix with dot so OLLIR parser recognizes it
        String suffix    = ollirTypes.toOllirType(field.getChild(0));
        String fieldName = field.get("name");
        return ".field " + fieldName + suffix + ";";
    }

    private String visitMethodDecl(JmmNode method, Void unused) {
        StringBuilder sb = new StringBuilder();

        // Signature
        sb.append(".method ");
        if (method.getBoolean("isPublic", false)) sb.append("public ");
        if (method.getBoolean("isStatic", false)) sb.append("static ");
        sb.append(method.get("name")).append("(");
        String params = method.getChild(1).getChildren(PARAM_DECL).stream()
                .map(this::emitParam)
                .collect(Collectors.joining(","));
        sb.append(params).append(")");

        // Return type
        var retNode = method.getChild(0);
        Type retT   = types.convertType(retNode);
        sb.append(ollirTypes.toOllirType(retT)).append(" {\n");

        // Body statements
        for (var stmt : method.getChildren(STMT)) {
            sb.append("    ").append(visit(stmt)).append("\n");
        }

        sb.append("}");
        return sb.toString();
    }

    private String emitParam(JmmNode param) {
        String suffix   = ollirTypes.toOllirType(param.getChild(0));
        return param.get("name") + suffix;
    }

    private String visitReturn(JmmNode ret, Void unused) {
        var expr = ret.getNumChildren() > 0
                ? exprVisitor.visit(ret.getChild(0))
                : OllirExprResult.EMPTY;

        StringBuilder code = new StringBuilder();
        code.append(expr.getComputation());

        String exprCode = expr.getCode();
        String suffix = exprCode.isEmpty()
                ? ".V"
                : exprCode.substring(exprCode.lastIndexOf('.'));
        code.append("ret").append(suffix);
        if (!exprCode.isEmpty()) {
            code.append(" ").append(exprCode);
        }
        code.append(";");
        return code.toString();
    }

    private String visitExprStmt(JmmNode stmt, Void unused) {
        // For calls and other expression statements
        var res = exprVisitor.visit(stmt.getChild(0));
        StringBuilder code = new StringBuilder();
        code.append(res.getComputation());
        code.append(res.getCode()).append(";");
        return code.toString();
    }
}
