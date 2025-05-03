package pt.up.fe.comp2025.optimization;

import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.analysis.table.Type;
import pt.up.fe.comp.jmm.ast.AJmmVisitor;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp2025.ast.Kind;
import pt.up.fe.comp2025.ast.TypeUtils;
import java.util.ArrayList;
import java.util.List;
import pt.up.fe.comp.jmm.analysis.table.Symbol;
import java.util.stream.Collectors;

import static pt.up.fe.comp2025.ast.Kind.*;

public class OllirExprGeneratorVisitor extends AJmmVisitor<Void, OllirExprResult> {
    private final SymbolTable table;
    private final TypeUtils types;
    private final OptUtils ollirTypes;
    private int tempVarCounter = 0;
    private int labelCounter = 0;
    private String currentMethod;

    public void setCurrentMethod(String methodName) {
        this.currentMethod = methodName;
    }

    public OllirExprGeneratorVisitor(SymbolTable table) {
        this.table = table;
        this.types = new TypeUtils(table);
        this.ollirTypes = new OptUtils(types);
        buildVisitor();
    }

    protected void buildVisitor() {
        // ----- Literals -----
        addVisit(INTEGER_LITERAL.getNodeName(), this::visitIntLiteral);
        addVisit(TRUE_EXPR.getNodeName(),    this::visitTrueExpr);
        addVisit(FALSE_EXPR.getNodeName(),   this::visitFalseExpr);
        addVisit(UNARY_EXPR.getNodeName(),   this::visitUnaryExpr);

        // ----- Variables -----
        addVisit(IDENTIFIER_EXPR.getNodeName(), this::visitIdentifier);
        addVisit(THIS_EXPR.getNodeName(),       this::visitThis);
        addVisit(VAR_REF_EXPR.getNodeName(),    this::visitVarRef);
        // in case your grammar actually emits a simpler "VarRef" node:
        addVisit("VarRef",                      this::visitVarRef);

        addVisit("FieldAccessExpr",      this::visitVarRef);

        // ----- Operations -----
        addVisit(BINARY_EXPR.getNodeName(),      this::visitBinaryExpr);
        addVisit(ARRAY_ACCESS_EXPR.getNodeName(),this::visitArrayAccess);
        // if grammar emits exactly "ArrayAccess" instead of "...Expr":
        addVisit("ArrayAccess",                  this::visitArrayAccess);

        // ----- Method calls -----
        addVisit(METHOD_CALL_EXPR.getNodeName(),       this::visitMethodCall);
        addVisit(LOCAL_METHOD_CALL_EXPR.getNodeName(), this::visitLocalMethodCall);

        // ----- New & init -----
        addVisit(NEW_CLASS_EXPR.getNodeName(),        this::visitNewClass);
        addVisit(NEW_ARRAY_EXPR.getNodeName(),        this::visitNewArray);
        addVisit(ARRAY_INIT_EXPR.getNodeName(),       this::visitArrayInit);
        addVisit(NEW_OBJECT_ARRAY_EXPR.getNodeName(), this::visitNewObjectArray);

        // ----- Other -----
        addVisit(LENGTH_EXPR.getNodeName(), this::visitLength);
        addVisit(PAREN_EXPR.getNodeName(),  this::visitParenExpr);

        // Fallback: log any unhandled expr‐node
        setDefaultVisit((node, unused) -> {
            System.err.println("UNHANDLED EXPR NODE: " + node.getKind());
            return new OllirExprResult("", "");
        });
    }


    private OllirExprResult visitIntLiteral(JmmNode node, Void unused) {
        String value = node.get("value");
        return new OllirExprResult("", value + ".i32");
    }

    private OllirExprResult visitParenExpr(JmmNode node, Void unused) {
        return visit(node.getChildren().get(0));
    }

    private OllirExprResult visitTrueExpr(JmmNode node, Void unused) {
        return new OllirExprResult("", "1.bool");
    }

    private OllirExprResult visitFalseExpr(JmmNode node, Void unused) {
        return new OllirExprResult("", "0.bool");
    }

    protected OllirExprResult visitIdentifier(JmmNode node, Void unused) {
        String name = node.get("name");
        var params = table.getParameters(currentMethod);
        var locals = table.getLocalVariables(currentMethod);
        boolean isParam = params != null && params.stream().anyMatch(p -> p.getName().equals(name));
        boolean isLocal = locals != null && locals.stream().anyMatch(l -> l.getName().equals(name));
        boolean isField = !isParam && !isLocal && table.getFields().stream().anyMatch(f -> f.getName().equals(name));

        Type varType = getVariableType(name);
        String suffix = ollirTypes.toOllirType(varType);
        String bare = suffix.substring(1);

        if (isField) {
            String tmp = generateTempVar();
            StringBuilder comp = new StringBuilder();
            comp.append(tmp).append(suffix)
                    .append(" :=.").append(bare)
                    .append(" getfield(this, ").append(name).append(suffix)
                    .append(").").append(bare).append(";\n");
            return new OllirExprResult(comp.toString(), tmp + suffix);
        }

        return new OllirExprResult("", name + suffix);
    }

    protected OllirExprResult visitVarRef(JmmNode node, Void unused) {
        // qualified field access: e.g. `qual.f` or `qual.length`
        OllirExprResult qual = visit(node.getChildren().get(0));
        String fieldName = node.get("name");

        // ---- special case: array length ----
        if (fieldName.equals("length")) {
            String tmp = generateTempVar();
            StringBuilder code = new StringBuilder();
            code.append(qual.getComputation())
                    .append(tmp).append(".i32 :=.i32 arraylength(")
                    .append(qual.getCode()).append(").i32;\n");
            return new OllirExprResult(code.toString(), tmp + ".i32");
        }

        // all other qualified fields fall through to getfield
        Type t      = getVariableType(fieldName);
        String suffix = ollirTypes.toOllirType(t);
        String base   = suffix.substring(1);

        String tmp = generateTempVar();
        StringBuilder code = new StringBuilder();
        code.append(qual.getComputation())
                .append(tmp).append(suffix)
                .append(" :=.").append(base)
                .append(" getfield(")
                .append(qual.getCode()).append(", ")
                .append(fieldName).append(suffix)
                .append(").").append(base).append(";\n");

        return new OllirExprResult(code.toString(), tmp + suffix);
    }

    // Look up only in the currentMethod
    private Type getVariableType(String name) {
        // 1) parameters of the current method
        var params = table.getParameters(currentMethod);
        if (params != null) {
            for (var p : params) {
                if (p.getName().equals(name)) return p.getType();
            }
        }

        // 2) locals of the current method
        var locals = table.getLocalVariables(currentMethod);
        if (locals != null) {
            for (var l : locals) {
                if (l.getName().equals(name)) return l.getType();
            }
        }

        // 3) fields of the class
        for (var f : table.getFields()) {
            if (f.getName().equals(name)) return f.getType();
        }

        // fallback (should not really happen)
        return new Type("int", false);
    }

    private OllirExprResult visitThis(JmmNode node, Void unused) {
        return new OllirExprResult("", "this");
    }

    private OllirExprResult visitBinaryExpr(JmmNode node, Void unused) {
        String op = node.get("op");
        if (op.equals("&&")) return visitAnd(node);

        OllirExprResult l = visit(node.getChildren().get(0));
        OllirExprResult r = visit(node.getChildren().get(1));

        String tmp = generateTempVar();
        String type = getBinaryExprType(op);

        StringBuilder comp = new StringBuilder();
        comp.append(l.getComputation())
                .append(r.getComputation())
                .append(tmp).append('.').append(type)
                .append(" :=.").append(type)
                .append(' ').append(l.getCode())
                .append(' ').append(getOllirOp(op)).append('.').append(type)
                .append(' ').append(r.getCode())
                .append(";\n");

        return new OllirExprResult(comp.toString(), tmp + "." + type);
    }

    private OllirExprResult visitAnd(JmmNode node) {
        OllirExprResult l = visit(node.getChildren().get(0));
        OllirExprResult r = visit(node.getChildren().get(1));

        String L_right = "L_r" + labelCounter++;
        String L_true = "L_t" + labelCounter++;
        String L_false = "L_f" + labelCounter++;
        String L_end = "L_e" + labelCounter++;
        String tmp = generateTempVar();

        StringBuilder code = new StringBuilder();
        code.append(l.getComputation())
                .append("if(").append(l.getCode()).append(") goto ").append(L_right).append(";\n")
                .append("goto ").append(L_false).append(";\n")
                .append(L_right).append(":\n")
                .append(r.getComputation())
                .append("if(").append(r.getCode()).append(") goto ").append(L_true).append(";\n")
                .append("goto ").append(L_false).append(";\n")
                .append(L_true).append(":\n")
                .append(tmp).append(".bool :=.bool 1.bool;\n")
                .append("goto ").append(L_end).append(";\n")
                .append(L_false).append(":\n")
                .append(tmp).append(".bool :=.bool 0.bool;\n")
                .append(L_end).append(":\n");

        return new OllirExprResult(code.toString(), tmp + ".bool");
    }

    private String getBinaryExprType(String op) {
        return (op.equals("&&") || op.equals("<")) ? "bool" : "i32";
    }

    private String getOllirOp(String op) {
        return switch (op) {
            case "+", "-", "*", "/", "&&", "<" -> op;
            default -> "??";
        };
    }


    protected OllirExprResult visitArrayAccess(JmmNode node, Void unused) {
        // 1) compute array reference and index
        OllirExprResult arrRes = visit(node.getChildren().get(0));
        OllirExprResult idxRes = visit(node.getChildren().get(1));

        // 2) determine element type and suffix
        Type elemType     = types.getExprType(node, table);
        String elemSuffix = ollirTypes.toOllirType(elemType);
        String elemBase   = elemSuffix.substring(1);

        // 3) emit load
        String tmp = generateTempVar();
        StringBuilder code = new StringBuilder();
        code.append(arrRes.getComputation())
                .append(idxRes.getComputation())
                .append(tmp).append(elemSuffix)
                .append(" :=.").append(elemBase)
                .append(" ").append(arrRes.getCode())
                .append("[").append(idxRes.getCode()).append("]")
                .append(elemSuffix).append(";\n");

        return new OllirExprResult(code.toString(), tmp + elemSuffix);
    }

    protected OllirExprResult visitMethodCall(JmmNode node, Void unused) {
        // target object
        JmmNode tgtNode = node.getChildren().get(0);
        OllirExprResult tgt = visit(tgtNode);
        StringBuilder comp = new StringBuilder(tgt.getComputation());

        String methodName = node.get("methodName");
        String className  = tgtNode.getKind().equals(IDENTIFIER_EXPR.getNodeName())
                ? tgtNode.get("name")
                : null;

        // flatten raw arguments, unwrapping any ArgList
        List<JmmNode> rawArgs = node.getChildren().subList(1, node.getNumChildren());
        List<JmmNode> argsNodes = new ArrayList<>();
        for (JmmNode rn : rawArgs) {
            if (rn.getKind().equals("ArgList")) {
                argsNodes.addAll(rn.getChildren());
            } else {
                argsNodes.add(rn);
            }
        }

        // evaluate argument expressions
        List<OllirExprResult> argResults = new ArrayList<>();
        for (JmmNode argNode : argsNodes) {
            OllirExprResult arg = visit(argNode);
            comp.append(arg.getComputation());
            argResults.add(arg);
        }

        // detect varargs
        boolean isVarargsMethod = false;
        List<Symbol> params = null;
        if (table.getMethods().contains(methodName)) {
            params = table.getParameters(methodName);
            if (params != null && !params.isEmpty()) {
                isVarargsMethod = params.get(params.size() - 1).getType().getName().endsWith("...");
            }
        }

        // if varargs, build array for extra args
        if (isVarargsMethod && params != null) {
            int fixedCount = params.size() - 1;
            if (argResults.size() > fixedCount) {
                String arrTmp = generateTempVar();
                String baseTypeName =
                        params.get(params.size() - 1).getType().getName().replace("...", "");
                Type baseType = new Type(baseTypeName, false);
                String elemSuf = ollirTypes.toOllirType(baseType);
                String arrSuf  = ".array" + elemSuf;
                String arrBare = arrSuf.substring(1);

                comp.append(arrTmp).append(arrSuf)
                        .append(" :=.").append(arrBare)
                        .append(" new(array, ")
                        .append(argResults.size() - fixedCount)
                        .append(elemSuf).append(")")
                        .append(arrSuf).append(";\n");

                for (int i = 0; i < argResults.size() - fixedCount; i++) {
                    OllirExprResult a = argResults.get(fixedCount + i);
                    comp.append(arrTmp)
                            .append("[").append(i).append(elemSuf).append("]")
                            .append(elemSuf)
                            .append(" :=.")
                            .append(elemSuf.substring(1))
                            .append(" ").append(a.getCode())
                            .append(";\n");
                }

                argResults = new ArrayList<>(argResults.subList(0, fixedCount));
                argResults.add(new OllirExprResult("", arrTmp + arrSuf));
            }
        }

        // build argument list
        StringBuilder argsList = new StringBuilder();
        for (int i = 0; i < argResults.size(); i++) {
            if (i > 0) argsList.append(", ");
            argsList.append(argResults.get(i).getCode());
        }

        // IO static call
        if (className != null && className.startsWith("io")) {
            comp.append("invokestatic(")
                    .append(className).append(", \"")
                    .append(methodName).append("\"");
            if (argsList.length() > 0) {
                comp.append(", ").append(argsList);
            }
            comp.append(").V;\n");
            return new OllirExprResult(comp.toString(), "");
        }

        // normal invokevirtual
        Type retType = table.getReturnType(methodName);
        String suffix = ollirTypes.toOllirType(retType);
        String tmp    = generateTempVar();
        comp.append(tmp).append(suffix)
                .append(" :=.").append(suffix.substring(1))
                .append(" invokevirtual(")
                .append(tgt.getCode()).append(", \"")
                .append(methodName).append("\"");
        if (argsList.length() > 0) {
            comp.append(", ").append(argsList);
        }
        comp.append(")").append(suffix).append(";\n");

        return new OllirExprResult(comp.toString(), tmp + suffix);
    }

    protected OllirExprResult visitLocalMethodCall(JmmNode node, Void unused) {
        String methodName = node.get("name");
        StringBuilder comp = new StringBuilder();

        // flatten raw arguments
        List<JmmNode> rawArgs = node.getChildren().stream().toList();
        List<JmmNode> argsNodes = new ArrayList<>();
        for (JmmNode rn : rawArgs) {
            if (rn.getKind().equals("ArgList")) {
                argsNodes.addAll(rn.getChildren());
            } else {
                argsNodes.add(rn);
            }
        }

        // evaluate argument expressions
        List<OllirExprResult> argResults = new ArrayList<>();
        for (JmmNode argNode : argsNodes) {
            OllirExprResult arg = visit(argNode);
            comp.append(arg.getComputation());
            argResults.add(arg);
        }

        // detect varargs
        boolean isVarargsMethod = false;
        List<Symbol> params = table.getParameters(methodName);
        if (params != null && !params.isEmpty()) {
            isVarargsMethod = params.get(params.size() - 1)
                    .getType()
                    .getName()
                    .endsWith("...");
        }

        // varargs array build
        if (isVarargsMethod && params != null) {
            int fixedCount = params.size() - 1;
            if (argResults.size() > fixedCount) {
                String arrTmp = generateTempVar();
                String baseTypeName =
                        params.get(params.size() - 1).getType().getName().replace("...", "");
                Type baseType = new Type(baseTypeName, false);
                String elemSuf = ollirTypes.toOllirType(baseType);
                String arrSuf  = ".array" + elemSuf;
                String arrBare = arrSuf.substring(1);

                comp.append(arrTmp).append(arrSuf)
                        .append(" :=.").append(arrBare)
                        .append(" new(array, ")
                        .append(argResults.size() - fixedCount)
                        .append(elemSuf).append(")")
                        .append(arrSuf).append(";\n");

                for (int i = 0; i < argResults.size() - fixedCount; i++) {
                    OllirExprResult a = argResults.get(fixedCount + i);
                    comp.append(arrTmp)
                            .append("[").append(i).append(elemSuf).append("]")
                            .append(elemSuf)
                            .append(" :=.")
                            .append(elemSuf.substring(1))
                            .append(" ").append(a.getCode())
                            .append(";\n");
                }

                argResults = new ArrayList<>(argResults.subList(0, fixedCount));
                argResults.add(new OllirExprResult("", arrTmp + arrSuf));
            }
        }

        // build argument list
        StringBuilder argsList = new StringBuilder();
        for (int i = 0; i < argResults.size(); i++) {
            if (i > 0) argsList.append(", ");
            argsList.append(argResults.get(i).getCode());
        }

        // invokevirtual on this
        Type retType = table.getReturnType(methodName);
        String suffix = ollirTypes.toOllirType(retType);
        String tmp    = generateTempVar();
        comp.append(tmp).append(suffix)
                .append(" :=.").append(suffix.substring(1))
                .append(" invokevirtual(this, \"")
                .append(methodName).append("\"");
        if (argsList.length() > 0) {
            comp.append(", ").append(argsList);
        }
        comp.append(")").append(suffix).append(";\n");

        return new OllirExprResult(comp.toString(), tmp + suffix);
    }

    private OllirExprResult visitNewClass(JmmNode node, Void unused) {
        String cname = node.get("name");
        String tmp = generateTempVar();
        String suffix = "." + cname;
        StringBuilder comp = new StringBuilder();
        comp.append(tmp).append(suffix)
                .append(" :=.").append(cname)
                .append(" new(").append(cname).append(").").append(cname).append(";\n");
        comp.append(tmp).append(suffix)
                .append(" :=.").append(cname)
                .append(" invokespecial(").append(tmp).append(suffix)
                .append(", \"<init>\").V;\n");
        return new OllirExprResult(comp.toString(), tmp + suffix);
    }

    protected OllirExprResult visitNewArray(JmmNode node, Void unused) {
        // (1) compute the size expression
        OllirExprResult sizeRes = visit(node.getChildren().get(0));
        StringBuilder code     = new StringBuilder(sizeRes.getComputation());

        // (2) get the JMM array type, then strip one "[]"
        Type arrayType = types.getExprType(node, table);         // e.g. name="int[]", isArray=true
        String baseName = arrayType.getName().replaceFirst("\\[\\]$", "");
        Type   elemType = new Type(baseName, false);             // e.g. name="int", isArray=false

        // (3) build suffixes
        String elemSuf = ollirTypes.toOllirType(elemType);      // ".i32"
        String arrSuf  = ".array" + elemSuf;                    // ".array.i32"

        // (4) emit the allocation
        String arrTmp = generateTempVar();
        code.append(arrTmp).append(arrSuf)
                .append(" :=.").append(arrSuf.substring(1))
                .append(" new(array, ").append(sizeRes.getCode())
                .append(")").append(arrSuf).append(";\n");

        return new OllirExprResult(code.toString(), arrTmp + arrSuf);
    }



    private OllirExprResult visitNewObjectArray(JmmNode node, Void unused) {
        OllirExprResult size = visit(node.getChildren().get(0));
        String cname = node.get("name");
        String tmp = generateTempVar();
        StringBuilder comp = new StringBuilder(size.getComputation());
        comp.append(tmp).append(".array.").append(cname)
                .append(" :=.array.").append(cname)
                .append(" new(array, ").append(size.getCode()).append(").array.").append(cname).append(";\n");
        return new OllirExprResult(comp.toString(), tmp + ".array." + cname);
    }

    protected OllirExprResult visitLength(JmmNode node, Void unused) {
        OllirExprResult arrRes = visit(node.getChildren().get(0));
        String tmp = generateTempVar();
        StringBuilder code = new StringBuilder(arrRes.getComputation());
        code.append(tmp).append(".i32 :=.i32 arraylength(")
                .append(arrRes.getCode()).append(").i32;\n");
        return new OllirExprResult(code.toString(), tmp + ".i32");
    }

    protected OllirExprResult visitArrayInit(JmmNode node, Void unused) {
        // unwrap any ArgList wrapper
        List<JmmNode> raw = node.getChildren();
        List<JmmNode> elems = raw.size() == 1 && raw.get(0).getKind().equals("ArgList")
                ? raw.get(0).getChildren()
                : raw;

        StringBuilder comp = new StringBuilder();
        List<String> codes = new ArrayList<>();
        for (JmmNode child : elems) {
            OllirExprResult er = visit(child);
            comp.append(er.getComputation());
            codes.add(er.getCode());
        }

        // assume int array initializer
        String elemSuffix = ".i32";
        String arrSuffix  = ".array" + elemSuffix;
        String arrBase    = arrSuffix.substring(1);

        int len = codes.size();
        String tmp = generateTempVar();
        comp.append(tmp).append(arrSuffix)
                .append(" :=.").append(arrBase)
                .append(" new(array, ").append(len).append(elemSuffix)
                .append(")").append(arrSuffix).append(";\n");

        for (int i = 0; i < len; i++) {
            comp.append(tmp)
                    .append("[").append(i).append(elemSuffix).append("]")
                    .append(elemSuffix)
                    .append(" :=.").append(elemSuffix.substring(1))
                    .append(" ").append(codes.get(i))
                    .append(";\n");
        }

        return new OllirExprResult(comp.toString(), tmp + arrSuffix);
    }

    private OllirExprResult visitUnaryExpr(JmmNode node, Void unused) {
        OllirExprResult inner = visit(node.getChildren().get(0));
        String tmp = generateTempVar();
        StringBuilder code = new StringBuilder();
        code.append(inner.getComputation())
                .append(tmp).append(".bool :=.bool !.bool ")
                .append(inner.getCode()).append(";\n");
        return new OllirExprResult(code.toString(), tmp + ".bool");
    }

    protected String generateTempVar() {
        return "t" + (tempVarCounter++);
    }
}