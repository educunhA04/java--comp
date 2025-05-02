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
    private int labelCounter   = 0;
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

    @Override
    protected void buildVisitor() {
        // Literals
        addVisit(INTEGER_LITERAL.getNodeName(), this::visitIntLiteral);
        addVisit(TRUE_EXPR.getNodeName(), this::visitTrueExpr);
        addVisit(FALSE_EXPR.getNodeName(), this::visitFalseExpr);

        addVisit(Kind.UNARY_EXPR.getNodeName(), this::visitUnaryExpr);

        // Variables
        addVisit(IDENTIFIER_EXPR.getNodeName(), this::visitIdentifier);
        addVisit(THIS_EXPR      .getNodeName(), this::visitThis);
        addVisit(VAR_REF_EXPR   .getNodeName(), this::visitVarRef);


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

        addVisit(PAREN_EXPR.getNodeName(), this::visitParenExpr);

        // Default: invalid produces no code
        setDefaultVisit((node, unused) -> new OllirExprResult("", ""));
    }

    private OllirExprResult visitIntLiteral(JmmNode node, Void unused) {
        String value = node.get("value");
        return new OllirExprResult("", value + ".i32");
    }

    private OllirExprResult visitParenExpr(JmmNode node, Void unused) {
        // Simply unwrap the parentheses and recurse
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
        // safely get params and locals (may be null)
        var params = table.getParameters(currentMethod);
        var locals = table.getLocalVariables(currentMethod);
        boolean isParam = params != null && params.stream()
                .anyMatch(p -> p.getName().equals(name));
        boolean isLocal = locals != null && locals.stream()
                .anyMatch(l -> l.getName().equals(name));
        boolean isField = !isParam && !isLocal &&
                table.getFields().stream()
                        .anyMatch(f -> f.getName().equals(name));

        // Figure out its true type
        Type varType = getVariableType(name);
        String suffix = ollirTypes.toOllirType(varType);  // e.g. ".i32"
        String bare   = suffix.substring(1);               // e.g. "i32"

        if (isField) {
            // only emit getfield when it's truly a class field
            String tmp = generateTempVar();
            StringBuilder comp = new StringBuilder();
            comp.append(tmp).append(suffix)
                    .append(" :=.").append(bare)
                    .append(" getfield(this, ").append(name).append(suffix)
                    .append(").").append(bare).append(";\n");
            return new OllirExprResult(comp.toString(), tmp + suffix);
        }

        // otherwise just reference the local/param by name
        return new OllirExprResult("", name + suffix);
    }


    private OllirExprResult visitVarRef(JmmNode node, Void unused) {
        // Make sure this node has two children: 'this' and 'f'
        OllirExprResult qual = visit(node.getChildren().get(0));
        String fieldName    = node.getChildren().get(1).get("name");

        Type    t      = getVariableType(fieldName);
        String  suffix = ollirTypes.toOllirType(t);  // e.g. ".i32"
        String  bare   = suffix.substring(1);        // e.g. "i32"

        String tmp = generateTempVar();
        StringBuilder code = new StringBuilder();
        code.append(qual.getComputation())
                .append(tmp).append(suffix)
                .append(" :=.").append(bare)
                .append(" getfield(")
                .append(qual.getCode()).append(", ")
                .append(fieldName).append(suffix)
                .append(").").append(bare).append(";\n");

        return new OllirExprResult(code.toString(), tmp + suffix);
    }




    private Type getVariableType(String name) {
        for (String m : table.getMethods()) {
            var p = table.getParameters(m).stream()
                    .filter(x -> x.getName().equals(name)).findFirst();
            if (p.isPresent()) return p.get().getType();
            var l = table.getLocalVariables(m).stream()
                    .filter(x -> x.getName().equals(name)).findFirst();
            if (l.isPresent()) return l.get().getType();
        }
        var f = table.getFields().stream()
                .filter(x -> x.getName().equals(name)).findFirst();
        return f.map(x -> x.getType()).orElse(new Type("int", false));
    }

    private OllirExprResult visitThis(JmmNode node, Void unused) {
        return new OllirExprResult("", "this");
    }

    private OllirExprResult visitAnd(JmmNode node) {
        OllirExprResult l = visit(node.getChildren().get(0));
        OllirExprResult r = visit(node.getChildren().get(1));

        String L_right = "L_r" + labelCounter++;
        String L_true  = "L_t" + labelCounter++;
        String L_false = "L_f" + labelCounter++;
        String L_end   = "L_e" + labelCounter++;
        String tmp     = generateTempVar();

        StringBuilder code = new StringBuilder();
        // Evaluate left
        code.append(l.getComputation());
        // if left true → test right, else → false
        code.append("if(")
                .append(l.getCode())
                .append(") goto ")
                .append(L_right)
                .append(";\n");
        code.append("goto ")
                .append(L_false)
                .append(";\n");

        // Evaluate right
        code.append(L_right).append(":\n");
        code.append(r.getComputation());
        // if right true → true, else → false
        code.append("if(")
                .append(r.getCode())
                .append(") goto ")
                .append(L_true)
                .append(";\n");
        code.append("goto ")
                .append(L_false)
                .append(";\n");

        // True branch
        code.append(L_true).append(":\n");
        code.append(tmp)
                .append(".bool :=.bool 1.bool;\n");
        code.append("goto ")
                .append(L_end)
                .append(";\n");

        // False branch
        code.append(L_false).append(":\n");
        code.append(tmp)
                .append(".bool :=.bool 0.bool;\n");

        // Join
        code.append(L_end).append(":\n");

        // Return the full short‐circuit code and the result var
        return new OllirExprResult(
                code.toString(),
                String.format("%s.bool", tmp)
        );
    }

    private OllirExprResult visitBinaryExpr(JmmNode node, Void unused) {
        String op = node.get("op");
        if (op.equals("&&")) return visitAnd(node);

        // fallback for all other ops (unchanged)
        OllirExprResult l = visit(node.getChildren().get(0));
        OllirExprResult r = visit(node.getChildren().get(1));
        String tmp  = generateTempVar();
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

        return new OllirExprResult(comp.toString(),
                tmp + "." + type);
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

    private OllirExprResult visitArrayAccess(JmmNode node, Void unused) {
        OllirExprResult arr = visit(node.getChildren().get(0));
        OllirExprResult idx = visit(node.getChildren().get(1));
        String tmp = generateTempVar();
        String comp = arr.getComputation() + idx.getComputation()
                + tmp + ".i32 :=.i32 " + arr.getCode()
                + "[" + idx.getCode() + "].i32;\n";
        return new OllirExprResult(comp, tmp + ".i32");
    }

    private OllirExprResult visitMethodCall(JmmNode node, Void unused) {
        OllirExprResult tgt = visit(node.getChildren().get(0));
        StringBuilder comp = new StringBuilder(tgt.getComputation());
        StringBuilder args = new StringBuilder();
        StringBuilder argComp = new StringBuilder();
        for (int i = 1; i < node.getNumChildren(); i++) {
            OllirExprResult a = visit(node.getChildren().get(i));
            argComp.append(a.getComputation());
            if (i > 1) args.append(", ");
            args.append(a.getCode());
        }
        comp.append(argComp);
        boolean lib = tgt.getCode().startsWith("io.");
        if (lib) {
            String libName = tgt.getCode().split("\\.")[0];
            comp.append("invokestatic(")
                    .append(libName).append(", \"")
                    .append(node.get("methodName")).append("\"");
            if (args.length() > 0) comp.append(", ").append(args);
            comp.append(").V;\n");
            return new OllirExprResult(comp.toString(), "");
        }
        Type retT = table.getMethods().contains(node.get("methodName"))
                ? table.getReturnType(node.get("methodName"))
                : new Type("int", false);
        String suffix = ollirTypes.toOllirType(retT);
        String tmp = generateTempVar();
        comp.append(tmp).append(suffix)
                .append(" :").append(suffix)
                .append(" invokevirtual(")
                .append(tgt.getCode()).append(", \"")
                .append(node.get("methodName")).append("\"");
        if (args.length() > 0) comp.append(", ").append(args);
        comp.append(")").append(suffix).append(";\n");
        return new OllirExprResult(comp.toString(), tmp + suffix);
    }

    private OllirExprResult visitLocalMethodCall(JmmNode node, Void unused) {
        StringBuilder comp = new StringBuilder();
        StringBuilder args = new StringBuilder();
        StringBuilder argComp = new StringBuilder();
        for (int i = 0; i < node.getNumChildren(); i++) {
            OllirExprResult a = visit(node.getChildren().get(i));
            argComp.append(a.getComputation());
            if (i > 0) args.append(", ");
            args.append(a.getCode());
        }
        comp.append(argComp);
        Type retT = table.getReturnType(node.get("name"));
        String suffix = ollirTypes.toOllirType(retT);
        String tmp = generateTempVar();
        comp.append(tmp).append(suffix)
                .append(" :").append(suffix)
                .append(" invokevirtual(this, \"")
                .append(node.get("name")).append("\"");
        if (args.length() > 0) comp.append(", ").append(args);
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

    private OllirExprResult visitNewArray(JmmNode node, Void unused) {
        OllirExprResult size = visit(node.getChildren().get(0));
        String tmp = generateTempVar();
        StringBuilder comp = new StringBuilder(size.getComputation());
        comp.append(tmp).append(".array.i32")
                .append(" :=.array.i32 new(array, ")
                .append(size.getCode()).append(").array.i32;\n");
        return new OllirExprResult(comp.toString(), tmp + ".array.i32");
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

    private OllirExprResult visitLength(JmmNode node, Void unused) {
        OllirExprResult arr = visit(node.getChildren().get(0));
        String tmp = generateTempVar();
        StringBuilder comp = new StringBuilder(arr.getComputation());
        comp.append(tmp).append(".i32")
                .append(" :=.i32 arraylength(")
                .append(arr.getCode()).append(").i32;\n");
        return new OllirExprResult(comp.toString(), tmp + ".i32");
    }

    private String generateTempVar() {
        return "t" + (tempVarCounter++);
    }

    private OllirExprResult visitUnaryExpr(JmmNode node, Void unused) {
        // Compute the inner expression first
        OllirExprResult inner = visit(node.getChildren().get(0));

        // Emit: tmp.bool :=.bool !.bool innerCode;
        String tmp = generateTempVar();
        StringBuilder code = new StringBuilder();
        code.append(inner.getComputation());
        code.append(tmp)
                .append(".bool :=.bool !.bool ")
                .append(inner.getCode())
                .append(";\n");

        return new OllirExprResult(code.toString(), tmp + ".bool");
    }
}
