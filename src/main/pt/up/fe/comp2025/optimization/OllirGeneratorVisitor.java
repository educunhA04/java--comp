package pt.up.fe.comp2025.optimization;

import pt.up.fe.comp.jmm.analysis.table.Symbol;
import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.analysis.table.Type;
import pt.up.fe.comp.jmm.ast.AJmmVisitor;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp2025.ast.TypeUtils;

import java.util.List;
import java.util.stream.Collectors;
import static pt.up.fe.comp2025.ast.Kind.*;

public class OllirGeneratorVisitor extends AJmmVisitor<Void, String> {

    private final SymbolTable table;
    private final TypeUtils types;
    private final OptUtils ollirTypes;
    private final OllirExprGeneratorVisitor exprVisitor;
    private String currentMethod;

    private static int labelCount = 0 ;

    public void setCurrentMethod(String methodName) {
        this.currentMethod = methodName;
    }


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

        addVisit(BLOCK_STMT.getNodeName(), this::visitBlockStmt);

        addVisit(IF_STMT.getNodeName(), this::visitIf);

        addVisit(WHILE_STMT.getNodeName(), this::visitWhile);

        setDefaultVisit((node, unused) -> "");
    }

    // In OllirGeneratorVisitor.java, add these two helpers:

    /**
     * Safely visit a statement node (for your .visit(...) calls).
     * Returns "" if node is null or malformed.
     */
    private String safeVisitStmt(JmmNode node) {
        return (node == null) ? "" : visit(node);
    }



    /**
     * Safely evaluate an expression node.
     * Returns an empty computation + code if node is null.
     */
    private OllirExprResult safeEvalExpr(JmmNode node) {
        return (node == null)
                ? new OllirExprResult("", "")
                : exprVisitor.visit(node);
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

        // Class‐level fields declared via FieldDecl
        for (var f : cls.getChildren(FIELD_DECL)) {
            code.append(visit(f)).append("\n");
        }
        // Also pick up VarDecl nodes at class scope
        for (var f : cls.getChildren(VAR_DECL)) {
            code.append(visitFieldDecl(f, null)).append("\n");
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


    protected String visitAssignStmt(JmmNode stmt, Void unused) {
        StringBuilder sb = new StringBuilder();

        // fetch method-scope parameters and locals
        var params = table.getParameters(currentMethod);
        var locals = table.getLocalVariables(currentMethod);
        List<Symbol> paramList = params == null ? List.of() : params;
        List<Symbol> localList = locals == null ? List.of() : locals;

        if (stmt.getKind().equals(ASSIGN_STMT.getNodeName())) {
            // --- ordinary x = e; ---
            String name = stmt.get("name");
            OllirExprResult rhs = exprVisitor.visit(stmt.getChild(0));
            sb.append(rhs.getComputation());

            boolean isParam = paramList.stream().anyMatch(p -> p.getName().equals(name));
            boolean isLocal = localList.stream().anyMatch(l -> l.getName().equals(name));
            boolean isField = !isParam && !isLocal &&
                    table.getFields().stream().anyMatch(f -> f.getName().equals(name));

            Type varType = getVariableType(name);
            String suffix = ollirTypes.toOllirType(varType);   // e.g. ".i32"
            String bare   = suffix.substring(1);                // e.g. "i32"

            if (isField) {
                sb.append("putfield(this, ")
                        .append(name).append(suffix)
                        .append(", ").append(rhs.getCode())
                        .append(").").append(bare)
                        .append(";\n");
            } else {
                sb.append(name).append(suffix)
                        .append(" :=.").append(bare)
                        .append(" ").append(rhs.getCode())
                        .append(";\n");
            }
        } else {
            // --- array assign: name[idx] = val; ---
            String name = stmt.get("name");

            // detect if 'name' is a field
            boolean isParam = paramList.stream().anyMatch(p -> p.getName().equals(name));
            boolean isLocal = localList.stream().anyMatch(l -> l.getName().equals(name));
            boolean isField = !isParam && !isLocal &&
                    table.getFields().stream().anyMatch(f -> f.getName().equals(name));

            // determine array type and suffix
            Type arrType = getVariableType(name);                      // e.g. int[]
            String arrSuffix = ollirTypes.toOllirType(arrType);         // e.g. ".array.i32"
            String arrBare   = arrSuffix.substring(1);                  // e.g. "array.i32"
            String arrRef;

            // hoist field getfield if needed
            if (isField) {
                String tmpArr = exprVisitor.generateTempVar();
                sb.append(tmpArr).append(arrSuffix)
                        .append(" :=.").append(arrBare)
                        .append(" getfield(this, ")
                        .append(name).append(arrSuffix)
                        .append(").").append(arrBare)
                        .append(";\n");
                arrRef = tmpArr + arrSuffix;
            } else {
                arrRef = name + arrSuffix;
            }

            // 1) evaluate and hoist index
            OllirExprResult idxRes = exprVisitor.visit(stmt.getChild(0));
            sb.append(idxRes.getComputation());
            String tmpIdx = exprVisitor.generateTempVar();
            sb.append(tmpIdx).append(".i32 :=.i32 ")
                    .append(idxRes.getCode()).append(";\n");

            // 2) evaluate and hoist value
            OllirExprResult valRes = exprVisitor.visit(stmt.getChild(1));
            sb.append(valRes.getComputation());
            // element type is base of array
            String elemName = arrType.getName().replace("[]", "");
            String elemSuf  = ollirTypes.toOllirType(new Type(elemName, false)); // ".i32"
            String elemBare = elemSuf.substring(1);                                // "i32"
            String tmpVal = exprVisitor.generateTempVar();
            sb.append(tmpVal).append(elemSuf)
                    .append(" :=.").append(elemBare)
                    .append(" ").append(valRes.getCode())
                    .append(";\n");

            // 3) single arraystore call
            // 3) emit direct array‐slot assignment
            sb.append(arrRef)                      // e.g. "a.array.i32" or "t7.array.i32"
                    .append("[")
                    .append(tmpIdx).append(".i32")       // e.g. "t2.i32"
                    .append("]")
                    .append(elemSuf)                     // ".i32"
                    .append(" :=.")
                    .append(elemBare)                    // "i32"
                    .append(" ")
                    .append(tmpVal).append(elemSuf)      // e.g. "t5.i32"
                    .append(";\n");

        }

        return sb.toString();
    }



    private String visitFieldDecl(JmmNode field, Void unused) {
        String suffix    = ollirTypes.toOllirType(field.getChild(0));
        String fieldName = field.get("name");
        return ".field " + fieldName + suffix + ";";
    }


    protected String visitMethodDecl(JmmNode method, Void unused) {
        String methodName = method.get("name");
        this.currentMethod = methodName;
        exprVisitor.setCurrentMethod(methodName);

        // Build the method signature
        StringBuilder sb = new StringBuilder();
        sb.append(".method ");
        if (method.getBoolean("isPublic", false)) sb.append("public ");
        if (method.getBoolean("isStatic", false)) sb.append("static ");
        sb.append(methodName)
                .append("(")
                .append(method.getChild(1).getChildren(PARAM_DECL).stream()
                        .map(this::emitParam)
                        .collect(Collectors.joining(",")))
                .append(")")
                .append(ollirTypes.toOllirType(
                        types.convertType(method.getChild(0))))
                .append(" {\n");

        // Track whether we already saw a ret
        boolean hasReturn = false;

        // Emit each stmt in the body
        for (var child : method.getChildren()) {
            String stmtCode = visit(child);
            if (!stmtCode.isBlank()) {
                sb.append("    ").append(stmtCode).append("\n");
                if (stmtCode.trim().startsWith("ret")) {
                    hasReturn = true;
                }
            }
        }

        // If this is a void method (".V") and no 'ret' was emitted, add one now
        String ollirRetType = ollirTypes.toOllirType(
                types.convertType(method.getChild(0)));  // e.g. ".V"
        if (".V".equals(ollirRetType) && !hasReturn) {
            sb.append("    ret.V;\n");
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

    private String visitBlockStmt(JmmNode block, Void unused) {
        StringBuilder code = new StringBuilder();
        // each child is itself a stmt node
        for (var stmt : block.getChildren()) {
            String stmtCode = visit(stmt);
            if (!stmtCode.isBlank()) {
                code.append(stmtCode);
                // indent/newline as you prefer; tests won’t mind extra newlines
                code.append("\n");
            }
        }
        return code.toString();
    }

    private String visitIf(JmmNode node, Void unused) {
        // 1) Need at least (cond) and (then)
        if (node.getNumChildren() < 2) return "";

        // 2) Extract AST nodes
        JmmNode condNode = node.getChild(0);
        JmmNode thenNode = node.getChild(1);

        // Check if there's an explicit else node, even if it might be empty
        boolean hasElseClause = node.getNumChildren() >= 3;
        JmmNode elseNode = hasElseClause ? node.getChild(2) : null;

        // 3) Evaluate the condition
        OllirExprResult cond = safeEvalExpr(condNode);
        StringBuilder code = new StringBuilder(cond.getComputation());
        String var = cond.getCode();

        // 4) Fresh labels
        int id = labelCount++;
        String thenLbl = "then_" + id;
        String elseLbl = "else_" + id;
        String endLbl = "endif_" + id;

        // 5) Branch: if true → then, else → else
        code.append("if(").append(var).append(") goto ").append(thenLbl).append(";\n")
                .append("goto ").append(elseLbl).append(";\n");

        // 6) THEN block
        code.append(thenLbl).append(":\n")
                .append(safeVisitStmt(thenNode)).append("\n")
                .append("goto ").append(endLbl).append(";\n");

        // 7) ELSE label (always emitted if there's an else clause)
        code.append(elseLbl).append(":\n");

        // Only append content if the else node has statements
        if (elseNode != null) {
            String elseCode = safeVisitStmt(elseNode);
            if (!elseCode.isBlank()) {
                code.append(elseCode).append("\n");
            }
        }

        // 8) JOIN
        code.append(endLbl).append(":\n");

        return code.toString();
    }


    private String visitWhile(JmmNode node, Void unused) {
        // need at least a condition + body
        if (node.getNumChildren() < 2) return "";

        JmmNode condNode = node.getChild(0);
        JmmNode bodyNode = node.getChild(1);

        int id = labelCount++;
        String condLbl = "whileCond_" + id;
        String bodyLbl = "whileBody_" + id;
        String endLbl  = "whileEnd_"  + id;

        StringBuilder code = new StringBuilder();
        // jump to test
        code.append("goto ").append(condLbl).append(";\n")
                // loop body
                .append(bodyLbl).append(":\n")
                .append(safeVisitStmt(bodyNode)).append("\n")
                // condition
                .append(condLbl).append(":\n");

        // evaluate condition safely
        OllirExprResult cond = safeEvalExpr(condNode);
        code.append(cond.getComputation())
                .append("if(").append(cond.getCode()).append(") goto ")
                .append(bodyLbl).append(";\n")
                // exit
                .append(endLbl).append(":\n");

        return code.toString();
    }



}
