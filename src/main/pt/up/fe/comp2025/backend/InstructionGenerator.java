package pt.up.fe.comp2025.backend;

import org.specs.comp.ollir.*;
import org.specs.comp.ollir.inst.*;
import org.specs.comp.ollir.tree.TreeNode;
import org.specs.comp.ollir.type.*;
import pt.up.fe.specs.util.classmap.FunctionClassMap;
import pt.up.fe.specs.util.exceptions.NotImplementedException;

import java.util.List;

/**
 * Handles generation of all types of instructions including arithmetic,
 * literals, control flow, memory operations, and method calls.
 */
public class InstructionGenerator {

    private static final String NL = "\n";

    private final JasminGenerator mainGenerator;
    private final JasminUtils types;

    public InstructionGenerator(JasminGenerator mainGenerator, JasminUtils types) {
        this.mainGenerator = mainGenerator;
        this.types = types;
    }

    public void registerInstructionGenerators(FunctionClassMap<TreeNode, String> generators) {
        // Assignment and basic operations
        generators.put(AssignInstruction.class, this::generateAssign);
        generators.put(SingleOpInstruction.class, this::generateSingleOp);
        generators.put(BinaryOpInstruction.class, this::generateBinaryOp);

        // Literals and operands
        generators.put(LiteralElement.class, this::generateLiteral);
        generators.put(Operand.class, this::generateOperand);

        // Control flow
        generators.put(ReturnInstruction.class, this::generateReturn);
        generators.put(SingleOpCondInstruction.class, this::generateSingleOpCond);
        generators.put(GotoInstruction.class, this::generateGoto);
        generators.put(OpCondInstruction.class, this::generateOpCond);

        // Memory operations
        generators.put(NewInstruction.class, this::generateNew);
        generators.put(PutFieldInstruction.class, this::generatePutField);
        generators.put(GetFieldInstruction.class, this::generateGetField);
        generators.put(ArrayLengthInstruction.class, this::generateArrayLength);

        // Method calls
        generators.put(InvokeVirtualInstruction.class, this::generateInvokeVirtual);
        generators.put(InvokeSpecialInstruction.class, this::generateInvokeSpecial);
        generators.put(InvokeStaticInstruction.class, this::generateInvokeStatic);
    }

    // ========== ARITHMETIC AND ASSIGNMENT OPERATIONS ==========

    public String generateAssign(AssignInstruction assign) {
        // Check for increment/decrement optimizations first
        String optimized = tryIncrementOptimization(assign);
        if (optimized != null) {
            return optimized;
        }

        var code = new StringBuilder();

        // Generate code for loading what's on the right
        code.append(mainGenerator.apply(assign.getRhs()));

        // Store value in the destination
        code.append(generateStore(assign.getDest()));

        return code.toString();
    }

    private String tryIncrementOptimization(AssignInstruction assign) {
        // Optimization: x = x + 1 or x = x - 1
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
                int regNum = mainGenerator.getCurrentMethod().getVarTable().get(dest.getName()).getVirtualReg();
                return "iinc " + regNum + " " + delta + NL;
            }
        }

        // Advanced optimization: x = y; with y = x + 1 (or -1)
        if (assign.getDest() instanceof Operand dest &&
                assign.getRhs() instanceof SingleOpInstruction rhsInst &&
                rhsInst.getSingleOperand() instanceof Operand rhsOp) {

            List<Instruction> instructions = mainGenerator.getCurrentMethod().getInstructions();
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
                        (binOp.getOperation().getOpType() == OperationType.ADD ||
                                binOp.getOperation().getOpType() == OperationType.SUB) &&
                        rightLit.getLiteral().equals("1")) {

                    int delta = binOp.getOperation().getOpType() == OperationType.ADD ? 1 : -1;
                    int regNum = mainGenerator.getCurrentMethod().getVarTable().get(dest.getName()).getVirtualReg();
                    return "iinc " + regNum + " " + delta + NL;
                }
            }
        }

        return null;
    }

    private String generateStore(Element lhs) {
        if (!(lhs instanceof Operand operand)) {
            throw new NotImplementedException(lhs.getClass());
        }

        var reg = mainGenerator.getCurrentMethod().getVarTable().get(operand.getName());
        var type = operand.getType();
        int regNum = reg.getVirtualReg();

        if (type instanceof BuiltinType builtinType) {
            switch (builtinType.getKind()) {
                case INT32:
                case BOOLEAN:
                    return (regNum >= 0 && regNum <= 3) ?
                            "istore_" + regNum + NL : "istore " + regNum + NL;
                case STRING:
                    return (regNum >= 0 && regNum <= 3) ?
                            "astore_" + regNum + NL : "astore " + regNum + NL;
                default:
                    throw new NotImplementedException("Store for type: " + builtinType.getKind());
            }
        } else if (type instanceof ClassType || type instanceof ArrayType) {
            return (regNum >= 0 && regNum <= 3) ?
                    "astore_" + regNum + NL : "astore " + regNum + NL;
        } else {
            throw new NotImplementedException("Store for type: " + type.getClass());
        }
    }

    public String generateBinaryOp(BinaryOpInstruction binaryOp) {
        var opType = binaryOp.getOperation().getOpType();

        // Handle special cases
        if (opType == OperationType.AND) {
            return generateLogicalAnd(binaryOp);
        }

        if (opType == OperationType.LTH) {
            return generateLessThan(binaryOp);
        }

        // Handle regular arithmetic operations
        var code = new StringBuilder();
        code.append(mainGenerator.apply(binaryOp.getLeftOperand()));
        code.append(mainGenerator.apply(binaryOp.getRightOperand()));

        var typePrefix = "i";
        var op = switch (opType) {
            case ADD -> "add";
            case SUB -> "sub";
            case MUL -> "mul";
            case DIV -> "div";
            default -> throw new NotImplementedException(opType);
        };

        code.append(typePrefix).append(op).append(NL);
        return code.toString();
    }

    private String generateLogicalAnd(BinaryOpInstruction binaryOp) {
        var code = new StringBuilder();
        String falseLabel = "AND_FALSE_" + System.nanoTime();
        String endLabel = "AND_END_" + System.nanoTime();

        code.append(mainGenerator.apply(binaryOp.getLeftOperand()));
        code.append("ifeq ").append(falseLabel).append(NL);
        code.append(mainGenerator.apply(binaryOp.getRightOperand()));
        code.append("ifeq ").append(falseLabel).append(NL);
        code.append("iconst_1").append(NL);
        code.append("goto ").append(endLabel).append(NL);
        code.append(falseLabel).append(":").append(NL);
        code.append("iconst_0").append(NL);
        code.append(endLabel).append(":").append(NL);
        return code.toString();
    }

    private String generateLessThan(BinaryOpInstruction binaryOp) {
        var code = new StringBuilder();
        var leftCode = mainGenerator.apply(binaryOp.getLeftOperand());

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

        var rightCode = mainGenerator.apply(binaryOp.getRightOperand());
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

    // ========== LITERALS AND OPERANDS ==========

    public String generateSingleOp(SingleOpInstruction singleOp) {
        return mainGenerator.apply(singleOp.getSingleOperand());
    }

    public String generateLiteral(LiteralElement literal) {
        String value = literal.getLiteral().replace("\"", "");
        int intValue;

        try {
            intValue = Integer.parseInt(value);
        } catch (NumberFormatException e) {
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

    public String generateOperand(Operand operand) {
        var reg = mainGenerator.getCurrentMethod().getVarTable().get(operand.getName());
        var type = operand.getType();
        int regNum = reg.getVirtualReg();

        if (type instanceof BuiltinType builtinType) {
            switch (builtinType.getKind()) {
                case INT32:
                case BOOLEAN:
                    return (regNum >= 0 && regNum <= 3) ?
                            "iload_" + regNum + NL : "iload " + regNum + NL;
                case STRING:
                    return (regNum >= 0 && regNum <= 3) ?
                            "aload_" + regNum + NL : "aload " + regNum + NL;
                default:
                    throw new NotImplementedException("Load for type: " + builtinType.getKind());
            }
        } else if (type instanceof ClassType || type instanceof ArrayType) {
            return (regNum >= 0 && regNum <= 3) ?
                    "aload_" + regNum + NL : "aload " + regNum + NL;
        } else {
            throw new NotImplementedException("Load for type: " + type.getClass());
        }
    }

    // ========== CONTROL FLOW ==========

    public String generateReturn(ReturnInstruction returnInst) {
        var code = new StringBuilder();

        if (returnInst.hasReturnValue()) {
            Element value = returnInst.getOperand().orElseThrow(() ->
                    new RuntimeException("Expected return value but none was present.")
            );
            code.append(mainGenerator.apply(value));
            code.append("ireturn").append(NL);
        } else {
            code.append("return").append(NL);
        }

        return code.toString();
    }

    public String generateSingleOpCond(SingleOpCondInstruction cond) {
        return mainGenerator.apply(cond.getCondition());
    }

    public String generateGoto(GotoInstruction jump) {
        return "goto " + jump.getLabel() + NL;
    }

    public String generateOpCond(OpCondInstruction cond) {
        StringBuilder code = new StringBuilder();
        Instruction condition = cond.getCondition();

        if (condition instanceof BinaryOpInstruction binOp) {
            code.append(mainGenerator.apply(binOp.getLeftOperand()));
            code.append(mainGenerator.apply(binOp.getRightOperand()));

            String jump = switch (binOp.getOperation().getOpType()) {
                case LTH -> "if_icmplt";
                case GTH -> "if_icmpgt";
                case EQ  -> "if_icmpeq";
                case NEQ -> "if_icmpne";
                case LTE -> "if_icmple";
                case GTE -> "if_icmpge";
                default -> throw new UnsupportedOperationException(
                        "Unsupported conditional operation: " + binOp.getOperation().getOpType());
            };

            code.append(jump).append(" ").append(cond.getLabel()).append(NL);
            return code.toString();
        }

        throw new UnsupportedOperationException(
                "OpCondInstruction not based on BinaryOpInstruction: " + condition.getClass());
    }

    // ========== MEMORY OPERATIONS ==========

    public String generateNew(NewInstruction newInst) {
        String classType = newInst.getReturnType().toString();
        String jasminClassName = extractClassName(classType);
        return "new " + jasminClassName + NL;
    }

    public String generatePutField(PutFieldInstruction putField) {
        StringBuilder code = new StringBuilder();

        code.append(mainGenerator.apply(putField.getObject()));
        code.append(mainGenerator.apply(putField.getValue()));

        String className = extractClassName(putField.getObject().getType().toString());
        String fieldName = putField.getField().getName();
        String jasminType = types.getJasminType(putField.getValue().getType());

        code.append("putfield ")
                .append(className).append("/")
                .append(fieldName).append(" ")
                .append(jasminType).append(NL);

        return code.toString();
    }

    public String generateGetField(GetFieldInstruction getField) {
        StringBuilder code = new StringBuilder();

        code.append(mainGenerator.apply(getField.getObject()));

        String className = extractClassName(getField.getObject().getType().toString());
        String fieldName = getField.getField().getName();
        String jasminType = types.getJasminType(getField.getFieldType());

        code.append("getfield ")
                .append(className).append("/")
                .append(fieldName).append(" ")
                .append(jasminType).append(NL);

        return code.toString();
    }

    public String generateArrayLength(ArrayLengthInstruction arrayLength) {
        StringBuilder code = new StringBuilder();
        code.append(mainGenerator.apply(arrayLength.getCaller()));
        code.append("arraylength").append(NL);
        return code.toString();
    }

    // ========== METHOD CALLS ==========

    public String generateInvokeSpecial(InvokeSpecialInstruction invoke) {
        StringBuilder code = new StringBuilder();

        code.append(mainGenerator.apply(invoke.getCaller()));

        for (Element arg : invoke.getArguments()) {
            code.append(mainGenerator.apply(arg));
        }

        String className = invoke.getSuperClass()
                .orElse(invoke.getCaller().getType().toString());
        className = extractClassName(className);

        String methodName = extractMethodName(invoke.getMethodName());

        StringBuilder paramTypes = new StringBuilder();
        for (Element arg : invoke.getArguments()) {
            paramTypes.append(types.getJasminType(arg.getType()));
        }

        String returnType = types.getJasminType(invoke.getReturnType());
        String methodSignature = "(" + paramTypes + ")" + returnType;

        code.append("invokespecial ")
                .append(className).append("/")
                .append(methodName)
                .append(methodSignature).append(NL);

        return code.toString();
    }

    public String generateInvokeVirtual(InvokeVirtualInstruction invoke) {
        StringBuilder code = new StringBuilder();

        code.append(mainGenerator.apply(invoke.getCaller()));

        for (Element arg : invoke.getArguments()) {
            code.append(mainGenerator.apply(arg));
        }

        String methodName = extractMethodName(invoke.getMethodName());
        String className = extractClassName(invoke.getCaller().getType().toString());
        String returnType = types.getJasminType(invoke.getReturnType());

        StringBuilder paramTypes = new StringBuilder();
        for (Element arg : invoke.getArguments()) {
            paramTypes.append(types.getJasminType(arg.getType()));
        }

        String methodSignature = "(" + paramTypes + ")" + returnType;

        code.append("invokevirtual ")
                .append(className).append("/")
                .append(methodName)
                .append(methodSignature).append(NL);

        return code.toString();
    }

    public String generateInvokeStatic(InvokeStaticInstruction invoke) {
        StringBuilder code = new StringBuilder();

        for (Element arg : invoke.getArguments()) {
            code.append(mainGenerator.apply(arg));
        }

        String methodName = extractMethodName(invoke.getMethodName());
        String className = determineStaticClassName(invoke, methodName);

        StringBuilder paramTypes = new StringBuilder();
        for (Element arg : invoke.getArguments()) {
            paramTypes.append(types.getJasminType(arg.getType()));
        }

        String returnType = types.getJasminType(invoke.getReturnType());
        String methodSignature = "(" + paramTypes + ")" + returnType;

        code.append("invokestatic ")
                .append(className).append("/")
                .append(methodName)
                .append(methodSignature).append(NL);

        return code.toString();
    }

    // ========== HELPER METHODS ==========

    private String extractMethodName(Element methodNameElement) {
        if (methodNameElement instanceof LiteralElement lit) {
            String literal = lit.getLiteral();
            // Handle cases like "func.STRING" -> "func"
            if (literal.contains(".")) {
                return literal.substring(0, literal.indexOf("."));
            }
            return literal;
        } else {
            String fullName = methodNameElement.toString();
            // Handle cases like "LiteralElement: func.STRING" -> "func"
            if (fullName.contains(": ") && fullName.contains(".")) {
                String afterColon = fullName.substring(fullName.indexOf(": ") + 2);
                if (afterColon.contains(".")) {
                    return afterColon.substring(0, afterColon.indexOf("."));
                }
                return afterColon;
            } else if (fullName.contains(": ")) {
                return fullName.substring(fullName.indexOf(": ") + 2);
            }
            return fullName;
        }
    }

    private String determineStaticClassName(InvokeStaticInstruction invoke, String methodName) {
        if (methodName.equals("print") || methodName.equals("println")) {
            return "io";
        }

        if (invoke.getCaller() instanceof LiteralElement lit) {
            String literal = lit.getLiteral();
            if (literal.startsWith("CLASS(") && literal.endsWith(")")) {
                return literal.substring(6, literal.length() - 1).replace('.', '/');
            } else {
                return literal.replace('.', '/');
            }
        } else {
            return invoke.getCaller().getType().toString().replace('.', '/');
        }
    }

    private String extractClassName(String typeString) {
        String className = typeString;

        // Handle THIS(ClassName) pattern
        if (className.startsWith("THIS(") && className.endsWith(")")) {
            className = className.substring(5, className.length() - 1);
        }
        // Handle OBJECTREF(ClassName) pattern
        else if (className.startsWith("OBJECTREF(") && className.endsWith(")")) {
            className = className.substring(10, className.length() - 1);
        }

        return className.replace('.', '/');
    }
}