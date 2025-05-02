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
        addVisit(Kind.ARRAY_INIT_EXPR.getNodeName(), this::visitArrayInit);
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

        // Evaluate left and right _expressions_, not identifiers!
        OllirExprResult l = visit(node.getChildren().get(0));
        OllirExprResult r = visit(node.getChildren().get(1));  // ensure this is the full access if it’s an ARRAY_ACCESS_EXPR

        // Now both l.getCode() and r.getCode() must end in “.i32” (not “.array.i32”)
        String tmp = generateTempVar();
        String type = getBinaryExprType(op);

        StringBuilder comp = new StringBuilder();
        comp.append(l.getComputation())
                .append(r.getComputation())
                .append(tmp).append('.').append(type)
                .append(" :=.").append(type)
                .append(' ').append(l.getCode())
                .append(' ').append(getOllirOp(op)).append('.').append(type)
                .append(' ').append(r.getCode())   // now this will be something like “tX.i32”
                .append(";\n");

        return new OllirExprResult(comp.toString(), tmp + "." + type);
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
        // 1) evaluate array & index
        OllirExprResult arrRes = visit(node.getChildren().get(0));
        OllirExprResult idxRes = visit(node.getChildren().get(1));
        StringBuilder code = new StringBuilder();
        code.append(arrRes.getComputation())
                .append(idxRes.getComputation());
        // 2) hoist index into reg
        String idxTmp = generateTempVar();
        code.append(idxTmp).append(".i32 :=.i32 ")
                .append(idxRes.getCode()).append(";\n");
        // 3) allocate load-temp & emit read
        //    figure element type
        Type elemType = types.getExprType(node, table);
        String suffix   = ollirTypes.toOllirType(elemType);    // e.g. “.i32”
        String bare     = suffix.substring(1);                 // e.g. “i32”
        String loadTmp  = generateTempVar();
        code.append(loadTmp).append(suffix)
                .append(" :=.").append(bare)
                .append(" ").append(arrRes.getCode())
                .append("[").append(idxTmp).append(suffix).append("]")
                .append(suffix).append(";\n");
        // 4) return
        return new OllirExprResult(code.toString(), loadTmp + suffix);
    }


    private OllirExprResult visitMethodCall(JmmNode node, Void unused) {
        // Target object (could be ioPlus for library calls)
        JmmNode targetNode = node.getChildren().get(0);
        OllirExprResult tgt = visit(targetNode);
        StringBuilder comp = new StringBuilder(tgt.getComputation());

        String methodName = node.get("methodName");
        String className = null;

        // Check if the target is an identifier and might be a static class (like ioPlus)
        if (targetNode.getKind().equals(IDENTIFIER_EXPR.getNodeName())) {
            className = targetNode.get("name");
        }

        // Check if this is a varargs method
        boolean isVarargsMethod = false;
        List<Symbol> params = null;
        if (table.getMethods().contains(methodName)) {
            params = table.getParameters(methodName);
            if (params != null && !params.isEmpty()) {
                isVarargsMethod = params.get(params.size() - 1).getType().getName().endsWith("...");
            }
        }

        // Collect argument computations & codes
        List<OllirExprResult> argResults = new ArrayList<>();
        for (int i = 1; i < node.getNumChildren(); i++) {
            OllirExprResult arg = visit(node.getChildren().get(i));
            comp.append(arg.getComputation());
            argResults.add(arg);
        }

        // Handle varargs arguments if needed
        if (isVarargsMethod && params != null) {
            // ... existing varargs handling code ...
        }

        // Build argument list
        StringBuilder argsList = new StringBuilder();
        for (int i = 0; i < argResults.size(); i++) {
            if (i > 0) argsList.append(", ");
            argsList.append(argResults.get(i).getCode());
        }

        // Handle library calls (e.g., ioPlus.printResult)
        if (className != null && className.startsWith("io")) {
            comp.append("invokestatic(")
                    .append(className)
                    .append(", \"").append(methodName).append("\"");
            if (argsList.length() > 0) {
                comp.append(", ").append(argsList);
            }
            comp.append(").V;\n");
            return new OllirExprResult(comp.toString(), "");
        }

        // Normal invokevirtual handling
        Type retType = table.getReturnType(methodName);
        String suffix = ollirTypes.toOllirType(retType);
        String tmp = generateTempVar();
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

    private OllirExprResult visitLocalMethodCall(JmmNode node, Void unused) {
        String methodName = node.get("name");
        StringBuilder comp = new StringBuilder();

        // Check if this is a varargs method
        boolean isVarargsMethod = false;
        List<Symbol> params = table.getParameters(methodName);
        if (params != null && !params.isEmpty()) {
            isVarargsMethod = params.get(params.size() - 1).getType().getName().endsWith("...");
        }

        // Collect argument computations & codes
        List<OllirExprResult> argResults = new ArrayList<>();
        for (int i = 0; i < node.getNumChildren(); i++) {
            OllirExprResult arg = visit(node.getChildren().get(i));
            comp.append(arg.getComputation());
            argResults.add(arg);
        }

        // Handle varargs arguments if needed
        String tmp = null;
        if (isVarargsMethod && params != null) {
            int fixedParamCount = params.size() - 1; // All except the last varargs parameter

            // If we have more arguments than fixed parameters, we need to create an array
            if (node.getNumChildren() > fixedParamCount) {
                // Create a temporary array for varargs arguments
                tmp = generateTempVar();
                Type varargsType = params.get(params.size() - 1).getType();
                String baseTypeName = varargsType.getName().replace("...", "");
                Type baseType = new Type(baseTypeName, false);
                String elemSuffix = ollirTypes.toOllirType(baseType);
                String arraySuffix = ".array" + elemSuffix;

                // Calculate varargs count (number of extra arguments)
                int varargsCount = node.getNumChildren() - fixedParamCount;

                // Create array
                comp.append(tmp).append(arraySuffix)
                        .append(" :=").append(arraySuffix)
                        .append(" new(array, ").append(varargsCount).append(".i32").append(")").append(arraySuffix).append(";\n");

                // Store each vararg in the array
                for (int i = 0; i < varargsCount; i++) {
                    OllirExprResult arg = argResults.get(fixedParamCount + i);
                    comp.append("arraystore(")
                            .append(tmp).append(arraySuffix).append(", ")
                            .append(i).append(".i32").append(", ")
                            .append(arg.getCode())
                            .append(").V;\n");
                }

                // Replace all varargs with the single array argument
                List<OllirExprResult> newArgResults = new ArrayList<>(argResults.subList(0, fixedParamCount));
                newArgResults.add(new OllirExprResult("", tmp + arraySuffix));
                argResults = newArgResults;
            }
        }

        // Build argument list
        StringBuilder argsList = new StringBuilder();
        for (int i = 0; i < argResults.size(); i++) {
            if (i > 0) argsList.append(", ");
            argsList.append(argResults.get(i).getCode());
        }

        // Get return type
        Type retType = table.getReturnType(methodName);
        String suffix = ollirTypes.toOllirType(retType);
        String bare = generateTempVar();

        // Generate invokevirtual call
        comp.append(tmp).append(suffix)
                .append(" :=.").append(bare)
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

    /**
     * Handles “new int[expr]” by generating a static call to the array‐library.
     */
    /**
     * Handles “new int[expr]” by emitting the builtin new operator:
     *   tX.array.i32 :=.array.i32 new(array, <size>).array.i32;
     */
    protected OllirExprResult visitNewArray(JmmNode node, Void unused) {
        // 1) build size
        OllirExprResult sizeRes = visit(node.getChildren().get(0));
        StringBuilder code = new StringBuilder(sizeRes.getComputation());
        // 2) hoist size into reg
        String sizeTmp = generateTempVar();
        code.append(sizeTmp).append(".i32 :=.i32 ")
                .append(sizeRes.getCode()).append(";\n");
        // 3) allocate array
        String arrTmp = generateTempVar();
        code.append(arrTmp).append(".array.i32 :=.array.i32 new(array, ")
                .append(sizeTmp).append(".i32).array.i32;\n");
        // 4) return temp
        return new OllirExprResult(code.toString(), arrTmp + ".array.i32");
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
        // 1) get the array
        OllirExprResult arrRes = visit(node.getChildren().get(0));
        StringBuilder code = new StringBuilder(arrRes.getComputation());
        // 2) emit length into its own temp
        String lenTmp = generateTempVar();
        code.append(lenTmp).append(".i32 :=.i32 arraylength(")
                .append(arrRes.getCode()).append(").i32;\n");
        // 3) return
        return new OllirExprResult(code.toString(), lenTmp + ".i32");
    }
    protected String generateTempVar() {
        return "t" + (tempVarCounter++);
    }
    /**
     * Handles “[e1, e2, …, eN]” by:
     *  1) evaluating each ei (so any calls inside get emitted),
     *  2) doing a static call to array.new( N ),
     *  3) storing each element back into that array,
     *  4) returning the temp holding the new array.
     */
    private OllirExprResult visitArrayInit(JmmNode node, Void unused) {
        // 1) evaluate all elements
        StringBuilder comp = new StringBuilder();
        List<String> codes = new ArrayList<>();
        for (var child : node.getChildren()) {
            OllirExprResult er = visit(child);
            comp.append(er.getComputation());
            codes.add(er.getCode());
        }

        // 2) figure out suffixes
        Type  elemT  = new Type("int", false);
        Type  arrT   = new Type("int", true);
        String elemS = ollirTypes.toOllirType(elemT);  // ".i32"
        String arrS  = ollirTypes.toOllirType(arrT);   // ".array.i32"
        String bareA = arrS.substring(1);              // "array.i32"

        // 3) allocate via static call
        int    len  = codes.size();
        String tmp  = generateTempVar();
        comp.append(tmp).append(arrS)
                .append(" :=.").append(bareA)
                .append(" invokestatic(array, \"new\", ")
                .append(len).append(elemS).append(")")
                .append(arrS).append(";\n");

        // 4) each element store
        for (int i = 0; i < len; i++) {
            comp.append("arraystore(")
                    .append(tmp).append(arrS).append(", ")
                    .append(i).append(elemS).append(", ")
                    .append(codes.get(i))
                    .append(").V;\n");
        }

        // 5) return
        return new OllirExprResult(comp.toString(), tmp + arrS);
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
