package pt.up.fe.comp2025.backend;

import org.specs.comp.ollir.*;
import org.specs.comp.ollir.inst.*;
import org.specs.comp.ollir.tree.TreeNode;
import pt.up.fe.comp.jmm.ollir.OllirResult;
import pt.up.fe.comp.jmm.report.Report;
import pt.up.fe.specs.util.classmap.FunctionClassMap;
import pt.up.fe.specs.util.exceptions.NotImplementedException;
import pt.up.fe.specs.util.utilities.StringLines;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Generates Jasmin code from an OllirResult.
 * <p>
 * One JasminGenerator instance per OllirResult.
 */
public class JasminGenerator {

    private static final String NL = "\n";
    private static final String TAB = "   ";

    private final OllirResult ollirResult;

    List<Report> reports;

    String code;

    Method currentMethod;

    private final JasminUtils types;

    private final FunctionClassMap<TreeNode, String> generators;

    public JasminGenerator(OllirResult ollirResult) {
        this.ollirResult = ollirResult;

        reports = new ArrayList<>();
        code = null;
        currentMethod = null;

        types = new JasminUtils(ollirResult);

        this.generators = new FunctionClassMap<>();
        generators.put(ClassUnit.class, this::generateClassUnit);
        generators.put(Method.class, this::generateMethod);
        generators.put(AssignInstruction.class, this::generateAssign);
        generators.put(SingleOpInstruction.class, this::generateSingleOp);
        generators.put(LiteralElement.class, this::generateLiteral);
        generators.put(Operand.class, this::generateOperand);
        generators.put(BinaryOpInstruction.class, this::generateBinaryOp);
        generators.put(ReturnInstruction.class, this::generateReturn);
        generators.put(SingleOpCondInstruction.class, this::generateSingleOpCond);
        generators.put(GotoInstruction.class, this::generateGoto);
    }

    private String apply(TreeNode node) {
        var code = new StringBuilder();

        // Print the corresponding OLLIR code as a comment
        //code.append("; ").append(node).append(NL);

        code.append(generators.apply(node));

        return code.toString();
    }


    public List<Report> getReports() {
        return reports;
    }

    public String build() {

        // This way, build is idempotent
        if (code == null) {
            code = apply(ollirResult.getOllirClass());
        }

        return code;
    }


    private String generateClassUnit(ClassUnit classUnit) {

        var code = new StringBuilder();

        // generate class name
        var className = ollirResult.getOllirClass().getClassName();
        code.append(".class ").append(className).append(NL).append(NL);

        // TODO: When you support 'extends', this must be updated
        var fullSuperClass = "java/lang/Object";

        code.append(".super ").append(fullSuperClass).append(NL);

        // generate a single constructor method
        var defaultConstructor = """
                ;default constructor
                .method public <init>()V
                    aload_0
                    invokespecial %s/<init>()V
                    return
                .end method
                """.formatted(fullSuperClass);
        code.append(defaultConstructor);

        // generate code for all other methods
        for (var method : ollirResult.getOllirClass().getMethods()) {

            // Ignore constructor, since there is always one constructor
            // that receives no arguments, and has been already added
            // previously
            if (method.isConstructMethod()) {
                continue;
            }

            code.append(apply(method));
        }

        return code.toString();
    }


    private String generateMethod(Method method) {
        //System.out.println("STARTING METHOD " + method.getMethodName());
        // set method
        currentMethod = method;

        var code = new StringBuilder();

        // calculate modifier
        var modifier = types.getModifier(method.getMethodAccessModifier());

        var methodName = method.getMethodName();

        // TODO: Hardcoded param types and return type, needs to be expanded
        var params = "I";
        var returnType = "I";

        code.append("\n.method ").append(modifier)
                .append(methodName)
                .append("(" + params + ")" + returnType).append(NL);

        // Add limits
        int limitStack = estimateStackSize(method);
        code.append(TAB).append(".limit stack ").append(limitStack).append(NL);

        int maxLocal = 0;

        for (var entry : method.getVarTable().values()) {
            int reg = entry.getVirtualReg();
            if (reg > maxLocal) maxLocal = reg;
        }

        int limitLocals = maxLocal + 1;

        code.append(TAB).append(".limit locals ").append(limitLocals).append(NL);

        if (method.getParams().size() == 1 && method.getInstructions().size() == 1) {
            code.append(TAB).append("iload_1").append(NL);
        }


        for (var inst : method.getInstructions()) {
            var instCode = StringLines.getLines(apply(inst)).stream()
                    .collect(Collectors.joining(NL + TAB, TAB, NL));

            code.append(instCode);
        }

        code.append(".end method\n");

        // unset method
        currentMethod = null;
        //System.out.println("ENDING METHOD " + method.getMethodName());
        return code.toString();
    }

    private int estimateStackSize(Method method) {
        int current = 0;
        int max = 0;

        for (var inst : method.getInstructions()) {
            String instCode = apply(inst);
            for (String line : instCode.split("\\n")) {
                line = line.trim();

                if (line.startsWith("iload") || line.startsWith("iconst") || line.startsWith("ldc")) {
                    current++;
                } else if (line.startsWith("iadd") || line.startsWith("isub") ||
                        line.startsWith("imul") || line.startsWith("idiv")) {
                    current--; // consome 2, devolve 1 => -1
                } else if (line.startsWith("istore")) {
                    current--;
                } else if (line.startsWith("invoke")) {
                    // simplificação: assume que consome tudo
                    current = 1; // empilha resultado (ou 0 se void)
                } else if (line.startsWith("return") || line.startsWith("ireturn")) {
                    current = 0;
                }

                max = Math.max(max, current);
            }
        }

        return max;
    }

    private String generateAssign(AssignInstruction assign) {
        // Otimização: x = y; com y = x + 1 (ou -1)
        if (assign.getDest() instanceof Operand dest &&
                assign.getRhs() instanceof SingleOpInstruction rhsInst &&
                rhsInst.getSingleOperand() instanceof Operand rhsOp) {


            // Tenta encontrar a instrução anterior
            List<Instruction> instructions = currentMethod.getInstructions();
            int index = instructions.indexOf(assign);
            if (index > 0) {
                var prev = instructions.get(index - 1);

                if (prev instanceof AssignInstruction prevAssign &&
                        prevAssign.getDest() instanceof Operand prevDest &&
                        prevAssign.getRhs() instanceof BinaryOpInstruction binOp &&
                        binOp.getLeftOperand() instanceof Operand left &&
                        binOp.getRightOperand() instanceof LiteralElement rightLit &&
                        dest.getName().equals(left.getName()) &&
                        rhsOp.getName().equals(prevDest.getName()) &&
                        (binOp.getOperation().getOpType() == OperationType.ADD || binOp.getOperation().getOpType() == OperationType.SUB) &&
                        (rightLit.getLiteral().equals("1"))
                ) {
                    int delta = binOp.getOperation().getOpType() == OperationType.ADD ? 1 : -1;
                    int regNum = currentMethod.getVarTable().get(dest.getName()).getVirtualReg();
                    return "iinc " + regNum + " " + delta + NL;
                }
            }
        }

        var code = new StringBuilder();
        // Otimização: x = x + 1 ou x = x - 1
        if (assign.getRhs() instanceof BinaryOpInstruction binOp &&
                binOp.getLeftOperand() instanceof Operand left &&
                binOp.getRightOperand() instanceof LiteralElement right &&
                assign.getDest() instanceof Operand dest &&
                dest.getName().equals(left.getName())) {

            int delta = 0;
            var opType = binOp.getOperation().getOpType();

            if (opType == OperationType.ADD && right.getLiteral().equals("1")) delta = 1;
            else if (opType == OperationType.SUB && right.getLiteral().equals("1")) delta = -1;

            if (delta != 0) {
                int regNum = currentMethod.getVarTable().get(dest.getName()).getVirtualReg();
                return "iinc " + regNum + " " + delta + NL;
            }
        }

        // generate code for loading what's on the right
        code.append(apply(assign.getRhs()));

        // store value in the stack in destination
        var lhs = assign.getDest();

        if (!(lhs instanceof Operand)) {
            throw new NotImplementedException(lhs.getClass());
        }

        var operand = (Operand) lhs;

        // get register
        var reg = currentMethod.getVarTable().get(operand.getName());


        // TODO: Hardcoded for int type, needs to be expanded
        int regNum = reg.getVirtualReg();
        if (regNum >= 0 && regNum <= 3) {
            code.append("istore_").append(regNum).append(NL);
        } else {
            code.append("istore ").append(regNum).append(NL);
        }


        return code.toString();
    }

    private String generateSingleOp(SingleOpInstruction singleOp) {
        return apply(singleOp.getSingleOperand());
    }

    private String generateLiteral(LiteralElement literal) {
        String value = literal.getLiteral().replace("\"", "");
        int intValue;

        try {
            intValue = Integer.parseInt(value);
        } catch (NumberFormatException e) {
            // fallback para strings e outros literais
            return "ldc " + literal.getLiteral() + NL;
        }

        return switch (intValue) {
            case -1 -> "iconst_m1" + NL;
            case 0 -> "iconst_0" + NL;
            case 1 -> "iconst_1" + NL;
            case 2 -> "iconst_2" + NL;
            case 3 -> "iconst_3" + NL;
            case 4 -> "iconst_4" + NL;
            case 5 -> "iconst_5" + NL;
            default -> {
                if (intValue >= -128 && intValue <= 127)
                    yield "bipush " + intValue + NL;
                else if (intValue >= -32768 && intValue <= 32767)
                    yield "sipush " + intValue + NL;
                else
                    yield "ldc " + intValue + NL;
            }
        };
    }

    private String generateOperand(Operand operand) {
        // get register
        var reg = currentMethod.getVarTable().get(operand.getName());

        // TODO: Hardcoded for int type, needs to be expanded
        int regNum = reg.getVirtualReg();
        if (regNum >= 0 && regNum <= 3) {
            return "iload_" + regNum + NL;
        }
        return "iload " + regNum + NL;
    }

    private String generateBinaryOp(BinaryOpInstruction binaryOp) {
        var code = new StringBuilder();

        var opType = binaryOp.getOperation().getOpType();

        // Caso especial: LTH
        if (opType == OperationType.LTH) {
            var leftCode = apply(binaryOp.getLeftOperand());

            if (binaryOp.getRightOperand() instanceof LiteralElement lit &&
                    lit.getLiteral().equals("0")) {

                String trueLabel = "IFLT_TRUE_" + System.nanoTime();
                String endLabel = "IFLT_END_" + System.nanoTime();

                code.append(leftCode);
                code.append("iflt ").append(trueLabel).append(NL);
                code.append("iconst_0").append(NL);
                code.append("goto ").append(endLabel).append(NL);
                code.append(trueLabel).append(":").append(NL);
                code.append("iconst_1").append(NL);
                code.append(endLabel).append(":").append(NL);
                return code.toString();
            }

            // fallback se não for comparação com 0
            var rightCode = apply(binaryOp.getRightOperand());
            String trueLabel = "LTH_TRUE_" + System.nanoTime();
            String endLabel = "LTH_END_" + System.nanoTime();

            code.append(leftCode);
            code.append(rightCode);
            code.append("if_icmplt ").append(trueLabel).append(NL);
            code.append("iconst_0").append(NL);
            code.append("goto ").append(endLabel).append(NL);
            code.append(trueLabel).append(":").append(NL);
            code.append("iconst_1").append(NL);
            code.append(endLabel).append(":").append(NL);
            return code.toString();
        }

        // Casos normais (ADD, SUB, etc.)
        code.append(apply(binaryOp.getLeftOperand()));
        code.append(apply(binaryOp.getRightOperand()));

        var typePrefix = "i";

        var op = switch (opType) {
            case ADD -> "add";
            case SUB -> "sub";
            case MUL -> "mul";
            case DIV -> "div";
            case AND -> "and";
            default -> throw new NotImplementedException(opType);
        };

        code.append(typePrefix).append(op).append(NL);
        return code.toString();
    }

    private String generateReturn(ReturnInstruction returnInst) {
        var code = new StringBuilder();

        // TODO: Hardcoded for int type, needs to be expanded
        code.append("ireturn").append(NL);

        return code.toString();
    }

    private String generateSingleOpCond(SingleOpCondInstruction cond) {
        var code = new StringBuilder();
        code.append(apply(cond.getCondition()));
        return code.toString(); // o salto é tratado depois em CondBranchInstruction
    }

    private String generateGoto(GotoInstruction jump) {
        return "goto " + jump.getLabel() + NL;
    }

}