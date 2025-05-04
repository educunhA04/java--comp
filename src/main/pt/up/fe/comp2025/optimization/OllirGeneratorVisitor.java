package pt.up.fe.comp2025.optimization;

import pt.up.fe.comp.jmm.analysis.table.Symbol;
import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.analysis.table.Type;
import pt.up.fe.comp.jmm.ast.AJmmVisitor;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp2025.ast.Kind;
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
    private static int labelCount = 0;

    public void setCurrentMethod(String methodName) {
        this.currentMethod = methodName;
    }

    public OllirGeneratorVisitor(SymbolTable table) {
        this.table = table;
        this.types = new TypeUtils(table);
        this.ollirTypes = new OptUtils(types);
        this.exprVisitor = new OllirExprGeneratorVisitor(table);
        buildVisitor();
    }

    // In OllirGeneratorVisitor.java
    @Override
    protected void buildVisitor() {
        addVisit(VAR_DECL.getNodeName(), this::visitVarDecl);
        addVisit(PROGRAM.getNodeName(), this::visitProgram);
        addVisit(CLASS_DECL.getNodeName(), this::visitClass);
        addVisit(FIELD_DECL.getNodeName(), this::visitFieldDecl);
        addVisit(METHOD_DECL.getNodeName(), this::visitMethodDecl);
        addVisit(RETURN_STMT.getNodeName(), this::visitReturn);
        addVisit(EXPR_STMT.getNodeName(), this::visitExprStmt);
        addVisit(ASSIGN_STMT.getNodeName(), this::visitAssignStmt);
        addVisit(ARRAY_ASSIGN_STMT.getNodeName(), this::visitAssignStmt);
        addVisit(BLOCK_STMT.getNodeName(), this::visitBlockStmt);
        addVisit(IF_STMT.getNodeName(), this::visitIf);
        addVisit(WHILE_STMT.getNodeName(), this::visitWhile);

        // ——————————————————————————————————————————————————————————————————————————
        // Ignore these grammar‐only nodes so they don’t hit the default “unhandled” case
        addVisit("IntType",           (node, u) -> "");
        addVisit("BooleanType",       (node, u) -> "");
        addVisit("VoidType",          (node, u) -> "");
        addVisit("IntArrayType",      (node, u) -> "");
        addVisit("ObjectArrayType",   (node, u) -> "");
        addVisit("VarargType",        (node, u) -> "");
        addVisit("paramList",         (node, u) -> "");
        addVisit("NormalParamDecl",   (node, u) -> "");
        addVisit("VarargsParamDecl",  (node, u) -> "");
        // ——————————————————————————————————————————————————————————————————————————

        setDefaultVisit((node, unused) -> {
            switch (node.getKind()) {
                case "IntType": case "BooleanType": case "VoidType":
                case "IntArrayType": case "ObjectArrayType": case "VarargType":
                case "paramList": case "NormalParamDecl": case "VarargsParamDecl":
                    return "";
                default:
                    System.err.println("UNHANDLED NODE: " + node.getKind());
                    return "";
            }
        });
    }


    private String safeVisitStmt(JmmNode node) {
        return (node == null) ? "" : visit(node);
    }

    private OllirExprResult safeEvalExpr(JmmNode node) {
        return (node == null) ? new OllirExprResult("", "") : exprVisitor.visit(node);
    }

    private String visitProgram(JmmNode prog, Void unused) {
        return visit(prog.getChildren(CLASS_DECL).get(0));
    }

    private String visitClass(JmmNode cls, Void unused) {
        StringBuilder code = new StringBuilder();
        String className = table.getClassName();
        code.append(className);
        if (table.getSuper() != null) {
            code.append(" extends ").append(table.getSuper());
        }
        code.append(" {\n\n");

        for (var f : cls.getChildren(FIELD_DECL)) {
            code.append(visit(f)).append("\n");
        }
        for (var f : cls.getChildren(VAR_DECL)) {
            code.append(visitFieldDecl(f, null)).append("\n");
        }
        code.append("\n");

        code.append(".construct ").append(className).append("().V {\n")
                .append("    invokespecial(this, \"<init>\").V;\n")
                .append("}\n\n");

        for (var m : cls.getChildren(METHOD_DECL)) {
            code.append(visit(m)).append("\n\n");
        }

        code.append("}\n");
        return code.toString();
    }

    private Type getVariableType(String name) {
        for (String method : table.getMethods()) {
            for (var param : table.getParameters(method)) {
                if (param.getName().equals(name)) {
                    return param.getType();
                }
            }
            for (var local : table.getLocalVariables(method)) {
                if (local.getName().equals(name)) {
                    return local.getType();
                }
            }
        }
        for (var field : table.getFields()) {
            if (field.getName().equals(name)) {
                return field.getType();
            }
        }
        throw new RuntimeException("Undefined variable or field: " + name);
    }

    protected String visitAssignStmt(JmmNode stmt, Void unused) {
        StringBuilder sb = new StringBuilder();
        var params    = table.getParameters(currentMethod);
        var locals    = table.getLocalVariables(currentMethod);
        List<Symbol> paramList = params == null ? List.of() : params;
        List<Symbol> localList = locals == null ? List.of() : locals;

        if (stmt.getKind().equals(ASSIGN_STMT.getNodeName())) {
            // --- normal “x = expr” ---
            String name  = stmt.get("name");
            Type varType = getVariableType(name);
            String suffix = ollirTypes.toOllirType(varType);      // e.g. “.i32” or “.array.i32”
            String bare   = suffix.substring(1);

            // evaluate RHS
            OllirExprResult rhs = exprVisitor.visit(stmt.getChild(0));
            sb.append(rhs.getComputation());

            boolean isParam = paramList.stream().anyMatch(p -> p.getName().equals(name));
            boolean isLocal = localList.stream().anyMatch(l -> l.getName().equals(name));
            boolean isField = !isParam && !isLocal
                    && table.getFields().stream().anyMatch(f -> f.getName().equals(name));

            if (isField) {
                // store into a field
                sb.append("putfield(this, ")
                        .append(name).append(suffix)
                        .append(", ").append(rhs.getCode())
                        .append(").").append(bare)
                        .append(";\n");
            } else {
                // store into a local or parameter
                sb.append(name).append(suffix)
                        .append(" :=.").append(bare)
                        .append(" ").append(rhs.getCode())
                        .append(";\n");
            }
        } else {
            // --- array write: “a[idx] = val” ---
            String name      = stmt.get("name");
            Type arrType     = getVariableType(name);                // e.g. int[]
            String arrSuffix = ollirTypes.toOllirType(arrType);      // e.g. “.array.i32”
            String elemName  = arrType.getName().replace("[]", "");  // “int”
            Type elemType    = new Type(elemName, false);
            String elemSuffix= ollirTypes.toOllirType(elemType);     // “.i32”
            String elemBase  = elemSuffix.substring(1);              // “i32”

            boolean isParam = paramList.stream().anyMatch(p -> p.getName().equals(name));
            boolean isLocal = localList.stream().anyMatch(l -> l.getName().equals(name));
            boolean isField = !isParam && !isLocal;

            // if it’s a field, load it into a temp first
            String arrRef;
            if (isField) {
                String tmpArr = exprVisitor.generateTempVar();
                sb.append(tmpArr).append(arrSuffix)
                        .append(" :=.").append(arrSuffix.substring(1))
                        .append(" getfield(this, ")
                        .append(name).append(arrSuffix)
                        .append(").").append(arrSuffix.substring(1))
                        .append(";\n");
                arrRef = tmpArr + arrSuffix;
            } else {
                arrRef = name + arrSuffix;
            }

            // index computation
            OllirExprResult idxRes = exprVisitor.visit(stmt.getChild(0));
            sb.append(idxRes.getComputation());
            String idxCode = idxRes.getCode();

            // value computation
            OllirExprResult valRes = exprVisitor.visit(stmt.getChild(1));
            sb.append(valRes.getComputation());
            String valCode = valRes.getCode();

            // emit the store
            sb.append(arrRef)
                    .append("[").append(idxCode).append("]")
                    .append(elemSuffix)
                    .append(" :=.").append(elemBase)
                    .append(" ").append(valCode)
                    .append(";\n");
        }

        return sb.toString();
    }
    private String visitFieldDecl(JmmNode field, Void unused) {
        String suffix = ollirTypes.toOllirType(field.getChild(0));
        String fieldName = field.get("name");
        return ".field " + fieldName + suffix + ";";
    }

    protected String visitMethodDecl(JmmNode method, Void unused) {
        String methodName = method.get("name");
        this.currentMethod = methodName;
        exprVisitor.setCurrentMethod(methodName);

        StringBuilder sb = new StringBuilder();
        sb.append(".method ");
        if (method.getBoolean("isPublic", false)) sb.append("public ");
        if (method.getBoolean("isStatic", false)) sb.append("static ");

        var params = table.getParameters(methodName);
        boolean isVarargs = false;
        if (params != null && !params.isEmpty()) {
            String last = params.get(params.size()-1).getType().getName();
            isVarargs = last.endsWith("...");
        }
        if (isVarargs) sb.append("varargs ");

        sb.append(methodName).append("(")
                .append(method.getChild(1).getChildren(PARAM_DECL).stream()
                        .map(this::emitParam)
                        .collect(Collectors.joining(",")))
                .append(")")
                .append(ollirTypes.toOllirType(types.convertType(method.getChild(0))))
                .append(" {\n");

        boolean hasReturn = false;
        for (var child : method.getChildren()) {
            String stmtCode = visit(child);
            if (!stmtCode.isBlank()) {
                sb.append("    ").append(stmtCode).append("\n");
                if (stmtCode.trim().startsWith("ret")) hasReturn = true;
            }
        }

        String retType = ollirTypes.toOllirType(types.convertType(method.getChild(0)));
        if (".V".equals(retType) && !hasReturn) {
            sb.append("    ret.V;\n");
        }

        sb.append("}");
        return sb.toString();
    }

    private String emitParam(JmmNode param) {
        String suffix = ollirTypes.toOllirType(param.getChild(0));
        return param.get("name") + suffix;
    }

    private String visitReturn(JmmNode ret, Void unused) {
        var expr = ret.getNumChildren() > 0 ?
                exprVisitor.visit(ret.getChild(0)) : new OllirExprResult("", "");

        StringBuilder code = new StringBuilder();
        code.append(expr.getComputation());

        String exprCode = expr.getCode();
        String suffix = exprCode.isEmpty() ?
                ".V" : exprCode.substring(exprCode.lastIndexOf('.'));
        code.append("ret").append(suffix);
        if (!exprCode.isEmpty()) {
            code.append(" ").append(exprCode);
        }
        code.append(";");
        return code.toString();
    }

    private String visitExprStmt(JmmNode stmt, Void unused) {
        var res = exprVisitor.visit(stmt.getChild(0));
        return res.getComputation();
    }

    private String visitBlockStmt(JmmNode block, Void unused) {
        StringBuilder code = new StringBuilder();
        for (var stmt : block.getChildren()) {
            String stmtCode = visit(stmt);
            if (!stmtCode.isBlank()) {
                code.append(stmtCode).append("\n");
            }
        }
        return code.toString();
    }

    protected String visitIf(JmmNode node, Void unused) {
        if (node.getNumChildren() < 2) return "";

        // 1) Extract children
        JmmNode condNode = node.getChild(0);
        JmmNode thenNode = node.getChild(1);
        JmmNode elseNode = node.getNumChildren() > 2 ? node.getChild(2) : null;

        // 2) Compute condition
        OllirExprResult cond = exprVisitor.visit(condNode);
        StringBuilder code = new StringBuilder(cond.getComputation());
        String var = cond.getCode();

        // 3) Prepare labels
        int id        = labelCount++;
        String L_then = "then_"  + id;
        String L_else = "else_"  + id;
        String L_end  = "endif_" + id;

        // 4) Determine if else‐block is actually empty
        boolean hasElse     = elseNode != null;
        String  elseCodeRaw = hasElse ? safeVisitStmt(elseNode) : "";
        String  elseTrim   = elseCodeRaw.trim();
        boolean emptyElse   = hasElse && elseTrim.isBlank();

        // 5) Emit branch to then or to (else or end)
        code.append("if(").append(var).append(") goto ").append(L_then).append(";\n");
        if (emptyElse) {
            // empty else → jump straight to end
            code.append("goto ").append(L_end).append(";\n");
        } else {
            // non‐empty else or placeholder → jump to else label
            code.append("goto ").append(hasElse ? L_else : L_end).append(";\n");
        }

        // 6) Emit then‐block
        code.append(L_then).append(":\n")
                .append(safeVisitStmt(thenNode)).append("\n")
                .append("goto ").append(L_end).append(";\n");

        // 7) Emit else label (always if `elseNode` existed in source)
        if (hasElse) {
            code.append(L_else).append(":\n");
            if (!emptyElse) {
                // only emit actual else code when non‐empty
                code.append(elseCodeRaw).append("\n");
            }
        }

        // 8) End label
        code.append(L_end).append(":\n");
        return code.toString();
    }


    private String visitWhile(JmmNode node, Void unused) {
        if (node.getNumChildren() < 2) return "";

        JmmNode condNode = node.getChild(0);
        JmmNode bodyNode = node.getChild(1);

        int id = labelCount++;
        String condLbl = "whileCond_" + id;
        String bodyLbl = "whileBody_" + id;
        String endLbl = "whileEnd_" + id;

        StringBuilder code = new StringBuilder();
        code.append("goto ").append(condLbl).append(";\n")
                .append(bodyLbl).append(":\n")
                .append(safeVisitStmt(bodyNode)).append("\n")
                .append(condLbl).append(":\n");

        OllirExprResult cond = safeEvalExpr(condNode);
        code.append(cond.getComputation())
                .append("if(").append(cond.getCode()).append(") goto ")
                .append(bodyLbl).append(";\n")
                .append(endLbl).append(":\n");

        return code.toString();
    }


    protected String visitVarDecl(JmmNode node, Void unused) {
        // name and declared type
        String name    = node.get("name");
        Type varType   = types.convertType(node.getChild(0));        // preserves isArray
        String suffix  = ollirTypes.toOllirType(varType);           // e.g. ".array.i32" or ".i32"
        String bare    = suffix.substring(1);

        // if there’s an initializer, emit it with the correct suffix
        if (node.getNumChildren() < 2) return "";
        OllirExprResult init = exprVisitor.visit(node.getChild(1));

        StringBuilder sb = new StringBuilder();
        sb.append(init.getComputation())
                .append(name).append(suffix)
                .append(" :=.").append(bare)
                .append(" ").append(init.getCode())
                .append(";\n");
        return sb.toString();
    }

}