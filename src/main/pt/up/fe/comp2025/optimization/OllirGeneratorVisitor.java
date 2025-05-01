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

        // after addVisit(EXPR_STMT...)
        // after your EXPR_STMT handler
        addVisit(ASSIGN_STMT.getNodeName(),       this::visitAssignStmt);
        addVisit(ARRAY_ASSIGN_STMT.getNodeName(), this::visitAssignStmt);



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

    private Type getVariableType(String name) {
        // 1) parameters of each method
        for (String method : table.getMethods()) {
            for (var param : table.getParameters(method)) {
                if (param.getName().equals(name)) {
                    return param.getType();
                }
            }
            // 2) local variables of each method
            for (var local : table.getLocalVariables(method)) {
                if (local.getName().equals(name)) {
                    return local.getType();
                }
            }
        }
        // 3) class fields
        for (var field : table.getFields()) {
            if (field.getName().equals(name)) {
                return field.getType();
            }
        }
        // Not found anywhere: error out
        throw new RuntimeException("Undefined variable or field: " + name);
    }



    // Somewhere in OllirGeneratorVisitor:
    private String visitAssignStmt(JmmNode stmt, Void unused) {
        StringBuilder code = new StringBuilder();

        if (stmt.getKind().equals(ASSIGN_STMT.getNodeName())) {
            // Simple assign: only child(0) is the RHS expression
            String name = stmt.get("name");
            OllirExprResult rhs = exprVisitor.visit(stmt.getChild(0));
            code.append(rhs.getComputation());

            boolean isField = table.getFields().stream()
                    .anyMatch(f -> f.getName().equals(name));
            Type varType = isField
                    ? table.getFields().stream()
                    .filter(f -> f.getName().equals(name))
                    .findFirst().get().getType()
                    :  getVariableType(name);
            String suffix = ollirTypes.toOllirType(varType);
            String bare   = suffix.substring(1);

            if (isField) {
                code.append("putfield(this, ")
                        .append(name).append(suffix)
                        .append(", ").append(rhs.getCode())
                        .append(").").append(bare).append(";\n");
            } else {
                code.append(name).append(suffix)
                        .append(" :=.").append(bare)
                        .append(" ").append(rhs.getCode())
                        .append(";\n");
            }

        } else {
            // ArrayAssignStmt: children [ index, RHS ], var name in stmt.get("name")
            String name = stmt.get("name");
            OllirExprResult idx = exprVisitor.visit(stmt.getChild(0));
            OllirExprResult val = exprVisitor.visit(stmt.getChild(1));
            code.append(idx.getComputation())
                    .append(val.getComputation())
                    .append("arraystore(")
                    .append(name).append(", ")
                    .append(idx.getCode()).append(", ")
                    .append(val.getCode())
                    .append(").V;\n");
        }

        return code.toString();
    }





    private String visitFieldDecl(JmmNode field, Void unused) {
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
                : new OllirExprResult("", "");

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

    // Updated: emit only the computation (which includes any assignments) for expr statements
    private String visitExprStmt(JmmNode stmt, Void unused) {
        var res = exprVisitor.visit(stmt.getChild(0));
        return res.getComputation();
    }
}
