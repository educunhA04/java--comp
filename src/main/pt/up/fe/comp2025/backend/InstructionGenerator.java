package pt.up.fe.comp2025.backend;

import org.specs.comp.ollir.*;
import org.specs.comp.ollir.inst.*;
import org.specs.comp.ollir.tree.TreeNode;
import org.specs.comp.ollir.type.*;
import pt.up.fe.specs.util.classmap.FunctionClassMap;
import pt.up.fe.specs.util.exceptions.NotImplementedException;

import java.lang.reflect.Method;
import java.util.List;

/**
 * Handles generation of all types of instructions including arithmetic,
 * literals, control flow, memory operations, and method calls.
 * Properly handles array operations.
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
        generators.put(UnaryOpInstruction.class, this::generateUnaryOp);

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

    // ========== ASSIGNMENT OPERATIONS ==========

    public String generateAssign(AssignInstruction assign) {
        // Check for increment/decrement optimizations first
        String optimized = tryIncrementOptimization(assign);
        if (optimized != null) {
            return optimized;
        }

        var code = new StringBuilder();

        // Check if this is an array assignment by examining the destination
        if (isArrayAssignment(assign)) {
            return generateArrayStore(assign);
        }

        // Regular assignment
        code.append(mainGenerator.apply(assign.getRhs()));
        code.append(generateStore(assign.getDest()));

        return code.toString();
    }

    private boolean isArrayAssignment(AssignInstruction assign) {
        // Check if destination represents an array access
        Element dest = assign.getDest();

        // Use reflection to check for ArrayOperand or similar
        String className = dest.getClass().getSimpleName();
        if (className.contains("Array")) {
            return true;
        }

        // Check by examining the toString representation
        String destStr = dest.toString();
        return destStr.contains("[") && destStr.contains("]") && destStr.contains(".i32");
    }

    private String generateArrayStore(AssignInstruction assign) {
        var code = new StringBuilder();
        Element dest = assign.getDest();

        try {
            // Use reflection to extract array information
            Method getArrayMethod = null;
            Method getIndexMethod = null;

            // Try different possible method names
            String[] arrayMethodNames = {"getArray", "getName", "getFirstOperand"};
            String[] indexMethodNames = {"getIndex", "getIndexOperands", "getSecondOperand"};

            for (String methodName : arrayMethodNames) {
                try {
                    getArrayMethod = dest.getClass().getMethod(methodName);
                    break;
                } catch (NoSuchMethodException e) {
                    // Try next method name
                }
            }

            for (String methodName : indexMethodNames) {
                try {
                    getIndexMethod = dest.getClass().getMethod(methodName);
                    break;
                } catch (NoSuchMethodException e) {
                    // Try next method name
                }
            }

            if (getArrayMethod != null && getIndexMethod != null) {
                Element arrayRef = (Element) getArrayMethod.invoke(dest);
                Object indexObj = getIndexMethod.invoke(dest);

                // Handle different index representations
                Element index = null;
                if (indexObj instanceof Element) {
                    index = (Element) indexObj;
                } else if (indexObj instanceof List) {
                    @SuppressWarnings("unchecked")
                    List<Element> indices = (List<Element>) indexObj;
                    if (!indices.isEmpty()) {
                        index = indices.get(0);
                    }
                }

                if (arrayRef != null && index != null) {
                    // Generate array store: array[index] = value
                    code.append(mainGenerator.apply(arrayRef));  // Load array reference
                    code.append(mainGenerator.apply(index));     // Load index
                    code.append(mainGenerator.apply(assign.getRhs())); // Load value

                    // Generate appropriate store instruction
                    Type arrayType = arrayRef.getType();
                    if (arrayType instanceof ArrayType arrType) {
                        Type elementType = arrType.getElementType();
                        if (elementType instanceof BuiltinType builtinType) {
                            switch (builtinType.getKind()) {
                                case INT32:
                                case BOOLEAN:
                                    code.append("iastore").append(NL);
                                    break;
                                default:
                                    code.append("aastore").append(NL);
                                    break;
                            }
                        } else {
                            code.append("aastore").append(NL);
                        }
                    } else {
                        code.append("iastore").append(NL); // Default to int array
                    }

                    return code.toString();
                }
            }
        } catch (Exception e) {
            // Fall back to manual parsing if reflection fails
            System.err.println("Reflection failed for array assignment, falling back: " + e.getMessage());
        }

        // Fallback: parse manually from string representation
        return parseArrayAssignmentFromString(assign);
    }

    private String parseArrayAssignmentFromString(AssignInstruction assign) {
        var code = new StringBuilder();
        String destStr = assign.getDest().toString();

        // Parse pattern like "a[temp1.i32].i32"
        if (destStr.contains("[") && destStr.contains("]")) {
            int bracketStart = destStr.indexOf('[');
            int bracketEnd = destStr.indexOf(']');

            String arrayName = destStr.substring(0, bracketStart);
            String indexName = destStr.substring(bracketStart + 1, bracketEnd);

            // Clean up the names
            arrayName = arrayName.trim();
            indexName = indexName.split("\\.")[0]; // Remove type suffix

            // Find the array and index operands in the variable table
            var varTable = mainGenerator.getCurrentMethod().getVarTable();

            if (varTable.containsKey(arrayName) && varTable.containsKey(indexName)) {
                // Generate array store
                int arrayReg = varTable.get(arrayName).getVirtualReg();
                int indexReg = varTable.get(indexName).getVirtualReg();

                // Load array reference
                if (arrayReg >= 0 && arrayReg <= 3) {
                    code.append("aload_").append(arrayReg).append(NL);
                } else {
                    code.append("aload ").append(arrayReg).append(NL);
                }

                // Load index
                if (indexReg >= 0 && indexReg <= 3) {
                    code.append("iload_").append(indexReg).append(NL);
                } else {
                    code.append("iload ").append(indexReg).append(NL);
                }

                // Load value
                code.append(mainGenerator.apply(assign.getRhs()));

                // Store in array
                code.append("iastore").append(NL);

                return code.toString();
            }
        }

        // Ultimate fallback - regular assignment
        code.append(mainGenerator.apply(assign.getRhs()));
        code.append(generateStore(assign.getDest()));
        return code.toString();
    }

    private String tryIncrementOptimization(AssignInstruction assign) {
        // Pattern 1: Direct increment/decrement: x = x + 1 or x = x - 1
        if (assign.getRhs() instanceof BinaryOpInstruction binOp &&
                binOp.getLeftOperand() instanceof Operand left &&
                binOp.getRightOperand() instanceof LiteralElement right &&
                assign.getDest() instanceof Operand dest &&
                dest.getName().equals(left.getName())) {

            int delta = getIncrementDelta(binOp.getOperation().getOpType(), right.getLiteral());
            if (delta != 0) {
                int regNum = mainGenerator.getCurrentMethod().getVarTable().get(dest.getName()).getVirtualReg();
                return "iinc " + regNum + " " + delta + NL;
            }
        }

        // Pattern 2: Two-instruction sequence optimization: y = x + 1; x = y;
        if (assign.getDest() instanceof Operand dest &&
                assign.getRhs() instanceof SingleOpInstruction rhsInst &&
                rhsInst.getSingleOperand() instanceof Operand rhsOp) {

            // Look for the previous instruction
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
                        rhsOp.getName().equals(prevDest.getName())) {

                    int delta = getIncrementDelta(binOp.getOperation().getOpType(), rightLit.getLiteral());
                    if (delta != 0) {
                        int regNum = mainGenerator.getCurrentMethod().getVarTable().get(dest.getName()).getVirtualReg();
                        return "iinc " + regNum + " " + delta + NL;
                    }
                }
            }
        }

        return null; // No optimization possible
    }

    // Helper method to determine increment/decrement delta
    private int getIncrementDelta(OperationType opType, String literal) {
        if (!literal.equals("1")) {
            return 0; // Only optimize for increment/decrement by 1
        }

        return switch (opType) {
            case ADD -> 1;
            case SUB -> -1;
            default -> 0;
        };
    }

    private String generateStore(Element lhs) {
        if (!(lhs instanceof Operand operand)) {
            return ""; // Array operations handled elsewhere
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

    // ========== SINGLE OPERATIONS ==========

    public String generateSingleOp(SingleOpInstruction singleOp) {
        Element operand = singleOp.getSingleOperand();

        // Check if this is an array access
        if (isArrayAccess(operand)) {
            return generateArrayLoad(operand);
        }

        return mainGenerator.apply(operand);
    }

    private boolean isArrayAccess(Element element) {
        // Check if element represents an array access
        String className = element.getClass().getSimpleName();
        if (className.contains("Array")) {
            return true;
        }

        String elementStr = element.toString();
        return elementStr.contains("[") && elementStr.contains("]") && elementStr.contains(".i32");
    }

    private String generateArrayLoad(Element element) {
        var code = new StringBuilder();

        try {
            // Use reflection to extract array information
            Method getArrayMethod = null;
            Method getIndexMethod = null;

            // Try different possible method names
            String[] arrayMethodNames = {"getArray", "getName", "getFirstOperand"};
            String[] indexMethodNames = {"getIndex", "getIndexOperands", "getSecondOperand"};

            for (String methodName : arrayMethodNames) {
                try {
                    getArrayMethod = element.getClass().getMethod(methodName);
                    break;
                } catch (NoSuchMethodException e) {
                    // Try next method name
                }
            }

            for (String methodName : indexMethodNames) {
                try {
                    getIndexMethod = element.getClass().getMethod(methodName);
                    break;
                } catch (NoSuchMethodException e) {
                    // Try next method name
                }
            }

            if (getArrayMethod != null && getIndexMethod != null) {
                Element arrayRef = (Element) getArrayMethod.invoke(element);
                Object indexObj = getIndexMethod.invoke(element);

                // Handle different index representations
                Element index = null;
                if (indexObj instanceof Element) {
                    index = (Element) indexObj;
                } else if (indexObj instanceof List) {
                    @SuppressWarnings("unchecked")
                    List<Element> indices = (List<Element>) indexObj;
                    if (!indices.isEmpty()) {
                        index = indices.get(0);
                    }
                }

                if (arrayRef != null && index != null) {
                    // Generate array load: array[index]
                    code.append(mainGenerator.apply(arrayRef));  // Load array reference
                    code.append(mainGenerator.apply(index));     // Load index

                    // Generate appropriate load instruction
                    Type arrayType = arrayRef.getType();
                    if (arrayType instanceof ArrayType arrType) {
                        Type elementType = arrType.getElementType();
                        if (elementType instanceof BuiltinType builtinType) {
                            switch (builtinType.getKind()) {
                                case INT32:
                                case BOOLEAN:
                                    code.append("iaload").append(NL);
                                    break;
                                default:
                                    code.append("aaload").append(NL);
                                    break;
                            }
                        } else {
                            code.append("aaload").append(NL);
                        }
                    } else {
                        code.append("iaload").append(NL); // Default to int array
                    }

                    return code.toString();
                }
            }
        } catch (Exception e) {
            // Fall back to manual parsing if reflection fails
            System.err.println("Reflection failed for array access, falling back: " + e.getMessage());
        }

        // Fallback: parse manually from string representation
        return parseArrayAccessFromString(element);
    }

    private String parseArrayAccessFromString(Element element) {
        var code = new StringBuilder();
        String elementStr = element.toString();

        // Parse pattern like "a[temp8.i32].i32"
        if (elementStr.contains("[") && elementStr.contains("]")) {
            int bracketStart = elementStr.indexOf('[');
            int bracketEnd = elementStr.indexOf(']');

            String arrayName = elementStr.substring(0, bracketStart);
            String indexName = elementStr.substring(bracketStart + 1, bracketEnd);

            // Clean up the names
            arrayName = arrayName.trim();
            indexName = indexName.split("\\.")[0]; // Remove type suffix

            // Find the array and index operands in the variable table
            var varTable = mainGenerator.getCurrentMethod().getVarTable();

            if (varTable.containsKey(arrayName) && varTable.containsKey(indexName)) {
                // Generate array load
                int arrayReg = varTable.get(arrayName).getVirtualReg();
                int indexReg = varTable.get(indexName).getVirtualReg();

                // Load array reference
                if (arrayReg >= 0 && arrayReg <= 3) {
                    code.append("aload_").append(arrayReg).append(NL);
                } else {
                    code.append("aload ").append(arrayReg).append(NL);
                }

                // Load index
                if (indexReg >= 0 && indexReg <= 3) {
                    code.append("iload_").append(indexReg).append(NL);
                } else {
                    code.append("iload ").append(indexReg).append(NL);
                }

                // Load from array
                code.append("iaload").append(NL);

                return code.toString();
            }
        }

        // Ultimate fallback - regular operand
        return mainGenerator.apply(element);
    }

    // ========== REST OF THE METHODS (unchanged) ==========

    public String generateBinaryOp(BinaryOpInstruction binaryOp) {
        var opType = binaryOp.getOperation().getOpType();

        // Handle special cases
        if (opType == OperationType.AND) {
            return generateLogicalAnd(binaryOp);
        }

        if (opType == OperationType.LTH) {
            return generateLessThan(binaryOp);
        }

        // Handle comparison operations that result in boolean values
        if (isComparisonOperation(opType)) {
            return generateComparison(binaryOp);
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

    private boolean isComparisonOperation(OperationType opType) {
        return opType == OperationType.LTH || opType == OperationType.GTH ||
                opType == OperationType.LTE || opType == OperationType.GTE ||
                opType == OperationType.EQ || opType == OperationType.NEQ;
    }

    private String generateComparison(BinaryOpInstruction binaryOp) {
        var code = new StringBuilder();
        var opType = binaryOp.getOperation().getOpType();

        code.append(mainGenerator.apply(binaryOp.getLeftOperand()));
        code.append(mainGenerator.apply(binaryOp.getRightOperand()));

        String trueLabel = "CMP_TRUE_" + System.nanoTime();
        String endLabel = "CMP_END_" + System.nanoTime();

        String jumpInst = switch (opType) {
            case LTH -> "if_icmplt";
            case GTH -> "if_icmpgt";
            case LTE -> "if_icmple";
            case GTE -> "if_icmpge";
            case EQ -> "if_icmpeq";
            case NEQ -> "if_icmpne";
            default -> throw new NotImplementedException("Comparison: " + opType);
        };

        code.append(jumpInst).append(" ").append(trueLabel).append(NL);
        code.append("iconst_0").append(NL); // false
        code.append("goto ").append(endLabel).append(NL);
        code.append(trueLabel).append(":").append(NL);
        code.append("iconst_1").append(NL); // true
        code.append(endLabel).append(":").append(NL);

        return code.toString();
    }

    public String generateUnaryOp(UnaryOpInstruction unaryOp) {
        var opType = unaryOp.getOperation().getOpType();
        var code = new StringBuilder();

        // Handle boolean NOT operation
        if (opType == OperationType.NOT || opType == OperationType.NOTB) {
            code.append(mainGenerator.apply(unaryOp.getOperand()));

            // Logical NOT: flip 0 to 1 and 1 to 0
            String trueLabel = "NOT_TRUE_" + System.nanoTime();
            String endLabel = "NOT_END_" + System.nanoTime();

            code.append("ifeq ").append(trueLabel).append(NL); // if operand == 0, jump to true
            code.append("iconst_0").append(NL); // operand was 1, result is 0
            code.append("goto ").append(endLabel).append(NL);
            code.append(trueLabel).append(":").append(NL);
            code.append("iconst_1").append(NL); // operand was 0, result is 1
            code.append(endLabel).append(":").append(NL);

            return code.toString();
        }


        throw new NotImplementedException("Unary operation: " + opType);
    }

    private String generateLogicalAnd(BinaryOpInstruction binaryOp) {
        // IMPORTANT: Constant folding for boolean literals
        if (binaryOp.getLeftOperand() instanceof LiteralElement left &&
                binaryOp.getRightOperand() instanceof LiteralElement right) {

            boolean leftVal = isTrue(left.getLiteral());
            boolean rightVal = isTrue(right.getLiteral());
            boolean result = leftVal && rightVal;

            return result ? "iconst_1" + NL : "iconst_0" + NL;
        }

        // Check if left operand is a constant false - short circuit to false
        if (binaryOp.getLeftOperand() instanceof LiteralElement left && !isTrue(left.getLiteral())) {
            return "iconst_0" + NL;
        }

        // Check if left operand is constant true - result is just the right operand
        if (binaryOp.getLeftOperand() instanceof LiteralElement left && isTrue(left.getLiteral())) {
            return mainGenerator.apply(binaryOp.getRightOperand());
        }

        // Generate full short-circuit evaluation for non-constant cases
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

    private boolean isTrue(String literal) {
        return "true".equals(literal) || "1".equals(literal);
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

    public String generateLiteral(LiteralElement literal) {
        String value = literal.getLiteral().replace("\"", "");

        // Handle boolean literals
        if ("true".equals(value) || "1.bool".equals(value)) {
            return "iconst_1" + NL;
        } else if ("false".equals(value) || "0.bool".equals(value)) {
            return "iconst_0" + NL;
        }

        // Handle typed literals (remove type suffix)
        if (value.contains(".")) {
            String[] parts = value.split("\\.");
            if (parts.length > 1) {
                String type = parts[parts.length - 1];
                if ("bool".equals(type)) {
                    // Boolean literal
                    String boolValue = parts[0];
                    return "true".equals(boolValue) || "1".equals(boolValue) ?
                            "iconst_1" + NL : "iconst_0" + NL;
                } else if ("i32".equals(type)) {
                    // Integer literal
                    value = parts[0];
                }
            }
        }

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
                    // Both int and boolean use iload/istore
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

            // Determine return instruction based on type
            Type returnType = value.getType();
            if (returnType instanceof BuiltinType builtinType) {
                switch (builtinType.getKind()) {
                    case INT32:
                    case BOOLEAN:
                        code.append("ireturn").append(NL);
                        break;
                    default:
                        code.append("areturn").append(NL);
                        break;
                }
            } else {
                code.append("areturn").append(NL);
            }
        } else {
            code.append("return").append(NL);
        }

        return code.toString();
    }

    public String generateSingleOpCond(SingleOpCondInstruction cond) {
        Instruction condition = cond.getCondition();

        // Handle boolean literal conditions
        if (condition instanceof SingleOpInstruction singleOp) {
            Element operand = singleOp.getSingleOperand();
            if (operand instanceof LiteralElement literal) {
                String value = literal.getLiteral();

                // Check for boolean literals
                if (value.equals("1.BOOLEAN") || value.equals("true")) {
                    // Always jump
                    return "goto " + cond.getLabel() + NL;
                } else if (value.equals("0.BOOLEAN") || value.equals("false")) {
                    // Never jump - return empty string
                    return "";
                }
            }
        }

        // Default behavior for non-literal conditions
        return mainGenerator.apply(condition) + "ifne " + cond.getLabel() + NL;
    }

    public String generateGoto(GotoInstruction jump) {
        return "goto " + jump.getLabel() + NL;
    }

    public String generateOpCond(OpCondInstruction cond) {
        StringBuilder code = new StringBuilder();
        Instruction condition = cond.getCondition();

        // SPECIAL CASE: Handle boolean literal conditions directly
        if (condition instanceof SingleOpInstruction singleOp) {
            Element operand = singleOp.getSingleOperand();
            if (operand instanceof LiteralElement literal) {
                String value = literal.getLiteral();

                // Check for boolean literals
                if (value.equals("1.bool") || value.equals("true")) {
                    // Always jump
                    return "goto " + cond.getLabel() + NL;
                } else if (value.equals("0.bool") || value.equals("false")) {
                    // Never jump - return empty string
                    return "";
                }
            }
        }

        if (condition instanceof BinaryOpInstruction binOp) {
            var opType = binOp.getOperation().getOpType();

            // For comparison operations, we can optimize by using direct comparisons
            if (isComparisonOperation(opType)) {
                code.append(mainGenerator.apply(binOp.getLeftOperand()));
                code.append(mainGenerator.apply(binOp.getRightOperand()));

                String jump = switch (opType) {
                    case LTH -> "if_icmplt";
                    case GTH -> "if_icmpgt";
                    case LTE -> "if_icmple";
                    case GTE -> "if_icmpge";
                    case EQ  -> "if_icmpeq";
                    case NEQ -> "if_icmpne";
                    default -> throw new UnsupportedOperationException(
                            "Unsupported conditional operation: " + opType);
                };

                code.append(jump).append(" ").append(cond.getLabel()).append(NL);
                return code.toString();
            }

            // Special handling for boolean comparisons with literals
            if (opType == OperationType.EQ || opType == OperationType.NEQ) {
                // Check if we're comparing with a boolean literal
                if (binOp.getRightOperand() instanceof LiteralElement rightLit) {
                    String literal = rightLit.getLiteral();
                    if ("true".equals(literal) || "1".equals(literal) ||
                            "false".equals(literal) || "0".equals(literal)) {

                        code.append(mainGenerator.apply(binOp.getLeftOperand()));

                        boolean isTrue = "true".equals(literal) || "1".equals(literal);
                        boolean isEquals = opType == OperationType.EQ;

                        if ((isTrue && isEquals) || (!isTrue && !isEquals)) {
                            code.append("ifne ").append(cond.getLabel()).append(NL);
                        } else {
                            code.append("ifeq ").append(cond.getLabel()).append(NL);
                        }
                        return code.toString();
                    }
                }
            }

            // For other binary operations (like AND, OR), evaluate and test result
            code.append(mainGenerator.apply(binOp));
            code.append("ifne ").append(cond.getLabel()).append(NL);
            return code.toString();
        }

        throw new UnsupportedOperationException(
                "OpCondInstruction not supported for condition type: " + condition.getClass());
    }

    // ========== MEMORY OPERATIONS ==========

    public String generateNew(NewInstruction newInst) {
        Type returnType = newInst.getReturnType();

        if (returnType instanceof ArrayType arrayType) {
            // Handle array creation
            Type elementType = arrayType.getElementType();

            // Generate code to load the size first
            var code = new StringBuilder();
            for (Element arg : newInst.getArguments()) {
                code.append(mainGenerator.apply(arg));
            }

            // For primitive arrays, use the primitive type code
            if (elementType instanceof BuiltinType builtinType) {
                String primitiveCode = switch (builtinType.getKind()) {
                    case INT32 -> "int";
                    case BOOLEAN -> "boolean";
                    default -> throw new NotImplementedException("Array type: " + builtinType.getKind());
                };
                code.append("newarray ").append(primitiveCode).append(NL);
            } else {
                // For object arrays, use anewarray
                String jasminType = types.getJasminType(elementType);
                // Remove the L and ; wrapper for anewarray
                if (jasminType.startsWith("L") && jasminType.endsWith(";")) {
                    jasminType = jasminType.substring(1, jasminType.length() - 1);
                }
                code.append("anewarray ").append(jasminType).append(NL);
            }

            return code.toString();
        } else {
            // Handle regular object creation
            String jasminClassName = extractClassName(returnType.toString());
            return "new " + jasminClassName + NL + "dup" + NL;
        }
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
        // Handle ioPlus methods first
        if (methodName.equals("printResult")) {
            return "ioPlus";
        }

        // Special handling for io methods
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