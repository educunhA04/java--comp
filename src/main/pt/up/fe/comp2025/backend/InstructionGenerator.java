package pt.up.fe.comp2025.backend;

import org.specs.comp.ollir.*;
import org.specs.comp.ollir.inst.*;
import org.specs.comp.ollir.tree.TreeNode;
import org.specs.comp.ollir.type.*;
import pt.up.fe.specs.util.classmap.FunctionClassMap;
import pt.up.fe.specs.util.exceptions.NotImplementedException;

import java.util.List;

public class InstructionGenerator {

    private static final String NL = "\n";

    private final JasminGenerator mainGenerator;
    private final JasminUtils types;

    public InstructionGenerator(JasminGenerator mainGenerator, JasminUtils types) {
        this.mainGenerator = mainGenerator;
        this.types = types;
    }

    // Register all instruction type generators with the main generator
    public void registerInstructionGenerators(FunctionClassMap<TreeNode, String> generators) {
        generators.put(AssignInstruction.class, this::generateAssign);
        generators.put(SingleOpInstruction.class, this::generateSingleOp);
        generators.put(BinaryOpInstruction.class, this::generateBinaryOp);
        generators.put(UnaryOpInstruction.class, this::generateUnaryOp);
        generators.put(LiteralElement.class, this::generateLiteral);
        generators.put(Operand.class, this::generateOperand);
        generators.put(ReturnInstruction.class, this::generateReturn);
        generators.put(SingleOpCondInstruction.class, this::generateSingleOpCond);
        generators.put(GotoInstruction.class, this::generateGoto);
        generators.put(OpCondInstruction.class, this::generateOpCond);
        generators.put(NewInstruction.class, this::generateNew);
        generators.put(PutFieldInstruction.class, this::generatePutField);
        generators.put(GetFieldInstruction.class, this::generateGetField);
        generators.put(ArrayLengthInstruction.class, this::generateArrayLength);
        generators.put(InvokeVirtualInstruction.class, this::generateInvokeVirtual);
        generators.put(InvokeSpecialInstruction.class, this::generateInvokeSpecial);
        generators.put(InvokeStaticInstruction.class, this::generateInvokeStatic);
    }

    public String generateAssign(AssignInstruction assign) {
        try {
            // Try increment optimization first (i++ becomes iinc)
            String optimized = tryIncrementOptimization(assign);
            if (optimized != null) {
                return optimized;
            }

            var code = new StringBuilder();

            // Handle array assignments specially
            if (isArrayAssignment(assign)) {
                return generateArrayStore(assign);
            }

            // Standard assignment: evaluate RHS then store in LHS
            code.append(mainGenerator.apply(assign.getRhs()));
            code.append(generateStore(assign.getDest()));

            return code.toString();
        } catch (Exception e) {
            throw new RuntimeException("Error generating assignment: " + assign + " - " + e.getMessage(), e);
        }
    }

    // Check if this is an array element assignment
    private boolean isArrayAssignment(AssignInstruction assign) {
        Element dest = assign.getDest();

        // Check if destination is an ArrayOperand
        return dest instanceof ArrayOperand;
    }

    private String generateArrayStore(AssignInstruction assign) {
        Element dest = assign.getDest();

        // Handle ArrayOperand with correct API
        if (dest instanceof ArrayOperand arrayOp) {
            return generateArrayStoreNative(arrayOp, assign.getRhs());
        }

        // This shouldn't happen since we check instanceof above, but fallback just in case
        return parseArrayAssignmentFromString(assign);
    }

    // Native OLLIR array store generation using correct API
    private String generateArrayStoreNative(ArrayOperand arrayOp, Instruction rhs) {
        var code = new StringBuilder();

        try {
            // The ArrayOperand itself represents the array variable
            // Get the array name and load it
            String arrayName = arrayOp.getName();
            var varTable = mainGenerator.getCurrentMethod().getVarTable();

            if (!varTable.containsKey(arrayName)) {
                throw new RuntimeException("Array variable not found: " + arrayName);
            }

            int arrayReg = varTable.get(arrayName).getVirtualReg();

            // Load array reference
            if (arrayReg >= 0 && arrayReg <= 3) {
                code.append("aload_").append(arrayReg).append(NL);
            } else {
                code.append("aload ").append(arrayReg).append(NL);
            }

            // Load index (assume single dimension for now)
            if (!arrayOp.getIndexOperands().isEmpty()) {
                Element indexElement = arrayOp.getIndexOperands().get(0);
                code.append(mainGenerator.apply(indexElement));
            }

            // Load value to store
            code.append(mainGenerator.apply(rhs));

            // Generate store instruction based on element type
            Type elementType = arrayOp.getType();
            if (elementType instanceof ArrayType arrayType) {
                Type elemType = arrayType.getElementType();
                if (elemType instanceof BuiltinType builtinType) {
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
                // If not ArrayType, assume int array for compatibility
                code.append("iastore").append(NL);
            }

            return code.toString();

        } catch (Exception e) {
            // Fallback to string parsing if native method fails
            return parseArrayAssignmentFromString(
                    new AssignInstruction(arrayOp, null, rhs)
            );
        }
    }

    // Parse array assignment from string representation (array[index] = value)
    private String parseArrayAssignmentFromString(AssignInstruction assign) {
        var code = new StringBuilder();
        String destStr = assign.getDest().toString();

        if (destStr.startsWith("ArrayOperand: ")) {
            String arrayExpr = destStr.substring("ArrayOperand: ".length());
            int bracketStart = arrayExpr.indexOf('[');
            int bracketEnd = arrayExpr.lastIndexOf(']');

            if (bracketStart >= 0 && bracketEnd > bracketStart) {
                String arrayName = arrayExpr.substring(0, bracketStart).trim();
                String indexPart = arrayExpr.substring(bracketStart + 1, bracketEnd);

                String indexName = null;
                if (indexPart.startsWith("Operand: ")) {
                    String indexStr = indexPart.substring("Operand: ".length());
                    if (indexStr.contains(".")) {
                        indexName = indexStr.split("\\.")[0];
                    } else {
                        indexName = indexStr;
                    }
                }

                var varTable = mainGenerator.getCurrentMethod().getVarTable();

                if (indexName != null && varTable.containsKey(arrayName) && varTable.containsKey(indexName)) {

                    int arrayReg = varTable.get(arrayName).getVirtualReg();
                    int indexReg = varTable.get(indexName).getVirtualReg();

                    // Load array reference
                    if (arrayReg >= 0 && arrayReg <= 3) {
                        code.append("aload_").append(arrayReg).append(NL);
                    } else {
                        code.append("aload ").append(arrayReg).append(NL);
                    }

                    // Load array index
                    if (indexReg >= 0 && indexReg <= 3) {
                        code.append("iload_").append(indexReg).append(NL);
                    } else {
                        code.append("iload ").append(indexReg).append(NL);
                    }

                    // Load value to store
                    code.append(mainGenerator.apply(assign.getRhs()));
                    // Store in array
                    code.append("iastore").append(NL);

                    return code.toString();
                }
            }
        }

        // Fallback to standard assignment
        code.append(mainGenerator.apply(assign.getRhs()));
        code.append(generateStore(assign.getDest()));
        return code.toString();
    }

    // Optimize simple increment/decrement operations to use iinc instruction
    private String tryIncrementOptimization(AssignInstruction assign) {
        try {
            // Pattern: var = var + 1 or var = var - 1
            if (assign.getRhs() instanceof BinaryOpInstruction binOp &&
                    binOp.getLeftOperand() instanceof Operand left &&
                    binOp.getRightOperand() instanceof LiteralElement right &&
                    assign.getDest() instanceof Operand dest &&
                    dest.getName().equals(left.getName())) {

                int delta = getIncrementDelta(binOp.getOperation().getOpType(), right.getLiteral());
                if (delta != 0) {
                    var varTable = mainGenerator.getCurrentMethod().getVarTable();
                    if (varTable.containsKey(dest.getName())) {
                        int regNum = varTable.get(dest.getName()).getVirtualReg();
                        return "iinc " + regNum + " " + delta + NL;
                    }
                }
            }

            // Pattern: temp = var + 1; var = temp (more complex increment pattern)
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
                            rhsOp.getName().equals(prevDest.getName())) {

                        int delta = getIncrementDelta(binOp.getOperation().getOpType(), rightLit.getLiteral());
                        if (delta != 0) {
                            var varTable = mainGenerator.getCurrentMethod().getVarTable();
                            if (varTable.containsKey(dest.getName())) {
                                int regNum = varTable.get(dest.getName()).getVirtualReg();
                                return "iinc " + regNum + " " + delta + NL;
                            }
                        }
                    }
                }
            }
        } catch (Exception e) {
            // If optimization fails, return null to use standard assignment
            return null;
        }

        return null;
    }

    // Get the delta value for increment optimization (+1 or -1)
    private int getIncrementDelta(OperationType opType, String literal) {
        if (!literal.equals("1")) {
            return 0;
        }

        return switch (opType) {
            case ADD -> 1;
            case SUB -> -1;
            default -> 0;
        };
    }

    // Generate store instruction based on variable type and register number
    private String generateStore(Element lhs) {
        if (!(lhs instanceof Operand operand)) {
            return "";
        }

        try {
            var varTable = mainGenerator.getCurrentMethod().getVarTable();
            if (!varTable.containsKey(operand.getName())) {
                throw new RuntimeException("Variable not found in symbol table: " + operand.getName());
            }

            var reg = varTable.get(operand.getName());
            var type = operand.getType();
            int regNum = reg.getVirtualReg();

            if (type instanceof BuiltinType builtinType) {
                switch (builtinType.getKind()) {
                    case INT32:
                    case BOOLEAN:
                        // Use optimized form for registers 0-3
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
        } catch (Exception e) {
            throw new RuntimeException("Error generating store for: " + operand + " - " + e.getMessage(), e);
        }
    }

    public String generateSingleOp(SingleOpInstruction singleOp) {
        try {
            Element operand = singleOp.getSingleOperand();

            // Handle array access specially
            if (isArrayAccess(operand)) {
                return generateArrayLoad(operand);
            }

            return mainGenerator.apply(operand);
        } catch (Exception e) {
            throw new RuntimeException("Error generating single op: " + singleOp + " - " + e.getMessage(), e);
        }
    }

    // Check if this element represents an array access
    private boolean isArrayAccess(Element element) {
        // Check if element is an ArrayOperand
        return element instanceof ArrayOperand;
    }

    private String generateArrayLoad(Element element) {
        // Handle ArrayOperand with correct API
        if (element instanceof ArrayOperand arrayOp) {
            return generateArrayLoadNative(arrayOp);
        }

        // Fallback to string parsing for other cases
        return parseArrayAccessFromString(element);
    }

    // Native OLLIR array load generation using correct API
    private String generateArrayLoadNative(ArrayOperand arrayOp) {
        try {
            var code = new StringBuilder();

            // The ArrayOperand itself represents the array variable
            String arrayName = arrayOp.getName();
            var varTable = mainGenerator.getCurrentMethod().getVarTable();

            if (!varTable.containsKey(arrayName)) {
                throw new RuntimeException("Array variable not found: " + arrayName);
            }

            int arrayReg = varTable.get(arrayName).getVirtualReg();

            // Load array reference
            if (arrayReg >= 0 && arrayReg <= 3) {
                code.append("aload_").append(arrayReg).append(NL);
            } else {
                code.append("aload ").append(arrayReg).append(NL);
            }

            // Load index (assume single dimension for now)
            if (!arrayOp.getIndexOperands().isEmpty()) {
                Element indexElement = arrayOp.getIndexOperands().get(0);
                code.append(mainGenerator.apply(indexElement));
            }

            // Generate array load instruction
            Type elementType = arrayOp.getType();
            if (elementType instanceof ArrayType arrayType) {
                Type elemType = arrayType.getElementType();
                if (elemType instanceof BuiltinType builtinType) {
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
                // If not ArrayType, assume int array for compatibility
                code.append("iaload").append(NL);
            }

            return code.toString();

        } catch (Exception e) {
            // Fallback to string parsing if native method fails
            return parseArrayAccessFromString(arrayOp);
        }
    }

    // Parse array access from string representation (array[index])
    private String parseArrayAccessFromString(Element element) {
        var code = new StringBuilder();
        String elementStr = element.toString();

        if (elementStr.startsWith("ArrayOperand: ")) {
            String arrayExpr = elementStr.substring("ArrayOperand: ".length());
            int bracketStart = arrayExpr.indexOf('[');
            int bracketEnd = arrayExpr.lastIndexOf(']');

            if (bracketStart >= 0 && bracketEnd > bracketStart) {
                String arrayName = arrayExpr.substring(0, bracketStart).trim();
                String indexPart = arrayExpr.substring(bracketStart + 1, bracketEnd);

                String indexName = null;
                if (indexPart.startsWith("Operand: ")) {
                    String indexStr = indexPart.substring("Operand: ".length());
                    if (indexStr.contains(".")) {
                        indexName = indexStr.split("\\.")[0];
                    } else {
                        indexName = indexStr;
                    }
                }

                var varTable = mainGenerator.getCurrentMethod().getVarTable();

                if (arrayName != null && indexName != null &&
                        varTable.containsKey(arrayName) && varTable.containsKey(indexName)) {

                    int arrayReg = varTable.get(arrayName).getVirtualReg();
                    int indexReg = varTable.get(indexName).getVirtualReg();

                    // Load array reference
                    code.append("aload ").append(arrayReg).append(NL);

                    // Load array index
                    if (indexReg >= 0 && indexReg <= 3) {
                        code.append("iload_").append(indexReg).append(NL);
                    } else {
                        code.append("iload ").append(indexReg).append(NL);
                    }

                    // Load array element
                    code.append("iaload").append(NL);
                    return code.toString();
                }
            }
        }

        return mainGenerator.apply(element);
    }

    public String generateBinaryOp(BinaryOpInstruction binaryOp) {
        try {
            var opType = binaryOp.getOperation().getOpType();

            // Special handling for logical AND
            if (opType == OperationType.AND) {
                return generateLogicalAnd(binaryOp);
            }

            // Special handling for less than comparison
            if (opType == OperationType.LTH) {
                return generateLessThan(binaryOp);
            }

            // Handle comparison operations
            if (isComparisonOperation(opType)) {
                return generateComparison(binaryOp);
            }

            // Standard arithmetic operations
            var code = new StringBuilder();
            code.append(mainGenerator.apply(binaryOp.getLeftOperand()));
            code.append(mainGenerator.apply(binaryOp.getRightOperand()));

            var typePrefix = "i"; // Integer operations
            var op = switch (opType) {
                case ADD -> "add";
                case SUB -> "sub";
                case MUL -> "mul";
                case DIV -> "div";
                default -> throw new NotImplementedException(opType);
            };

            code.append(typePrefix).append(op).append(NL);
            return code.toString();
        } catch (Exception e) {
            throw new RuntimeException("Error generating binary op: " + binaryOp + " - " + e.getMessage(), e);
        }
    }

    // Check if operation is a comparison
    private boolean isComparisonOperation(OperationType opType) {
        return opType == OperationType.LTH || opType == OperationType.GTH ||
                opType == OperationType.LTE || opType == OperationType.GTE ||
                opType == OperationType.EQ || opType == OperationType.NEQ;
    }

    // Generate comparison operations that return boolean values
    private String generateComparison(BinaryOpInstruction binaryOp) {
        var code = new StringBuilder();
        var opType = binaryOp.getOperation().getOpType();

        code.append(mainGenerator.apply(binaryOp.getLeftOperand()));
        code.append(mainGenerator.apply(binaryOp.getRightOperand()));

        // Generate unique labels for each comparison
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

        // Jump to true label if condition is met, otherwise push false
        code.append(jumpInst).append(" ").append(trueLabel).append(NL);
        code.append("iconst_0").append(NL);  // false
        code.append("goto ").append(endLabel).append(NL);
        code.append(trueLabel).append(":").append(NL);
        code.append("iconst_1").append(NL);  // true
        code.append(endLabel).append(":").append(NL);

        return code.toString();
    }

    public String generateUnaryOp(UnaryOpInstruction unaryOp) {
        try {
            var opType = unaryOp.getOperation().getOpType();
            var code = new StringBuilder();

            // Handle logical NOT operation
            if (opType == OperationType.NOT || opType == OperationType.NOTB) {
                code.append(mainGenerator.apply(unaryOp.getOperand()));

                String trueLabel = "NOT_TRUE_" + System.nanoTime();
                String endLabel = "NOT_END_" + System.nanoTime();

                // If operand is 0 (false), jump to true label
                code.append("ifeq ").append(trueLabel).append(NL);
                code.append("iconst_0").append(NL);  // NOT true = false
                code.append("goto ").append(endLabel).append(NL);
                code.append(trueLabel).append(":").append(NL);
                code.append("iconst_1").append(NL);  // NOT false = true
                code.append(endLabel).append(":").append(NL);

                return code.toString();
            }

            throw new NotImplementedException("Unary operation: " + opType);
        } catch (Exception e) {
            throw new RuntimeException("Error generating unary op: " + unaryOp + " - " + e.getMessage(), e);
        }
    }

    // Generate logical AND with short-circuit evaluation
    private String generateLogicalAnd(BinaryOpInstruction binaryOp) {
        // Constant folding optimization
        if (binaryOp.getLeftOperand() instanceof LiteralElement left &&
                binaryOp.getRightOperand() instanceof LiteralElement right) {

            boolean leftVal = isTrue(left.getLiteral());
            boolean rightVal = isTrue(right.getLiteral());
            boolean result = leftVal && rightVal;

            return result ? "iconst_1" + NL : "iconst_0" + NL;
        }

        // Short-circuit: if left is false, result is false
        if (binaryOp.getLeftOperand() instanceof LiteralElement left && !isTrue(left.getLiteral())) {
            return "iconst_0" + NL;
        }

        // Short-circuit: if left is true, result is right operand
        if (binaryOp.getLeftOperand() instanceof LiteralElement left && isTrue(left.getLiteral())) {
            return mainGenerator.apply(binaryOp.getRightOperand());
        }

        // Standard short-circuit AND evaluation
        var code = new StringBuilder();
        String falseLabel = "AND_FALSE_" + System.nanoTime();
        String endLabel = "AND_END_" + System.nanoTime();

        code.append(mainGenerator.apply(binaryOp.getLeftOperand()));
        code.append("ifeq ").append(falseLabel).append(NL);  // If left is false, jump to false
        code.append(mainGenerator.apply(binaryOp.getRightOperand()));
        code.append("ifeq ").append(falseLabel).append(NL);  // If right is false, jump to false
        code.append("iconst_1").append(NL);  // Both true
        code.append("goto ").append(endLabel).append(NL);
        code.append(falseLabel).append(":").append(NL);
        code.append("iconst_0").append(NL);  // One or both false
        code.append(endLabel).append(":").append(NL);
        return code.toString();
    }

    // Check if a literal represents true
    private boolean isTrue(String literal) {
        return "true".equals(literal) || "1".equals(literal);
    }

    // Optimized less than comparison
    private String generateLessThan(BinaryOpInstruction binaryOp) {
        var code = new StringBuilder();
        var leftCode = mainGenerator.apply(binaryOp.getLeftOperand());

        // Optimization: comparison with zero uses iflt instead of if_icmplt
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

        // Standard two-operand comparison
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

    public String generateLiteral(LiteralElement literal) {
        try {
            String value = literal.getLiteral().replace("\"", "");

            // Handle boolean literals
            if ("true".equals(value) || "1.bool".equals(value) || "1.BOOLEAN".equals(value)) {
                return "iconst_1" + NL;
            } else if ("false".equals(value) || "0.bool".equals(value) || "0.BOOLEAN".equals(value)) {
                return "iconst_0" + NL;
            }

            // Handle typed literals (value.type format)
            if (value.contains(".")) {
                String[] parts = value.split("\\.");
                if (parts.length > 1) {
                    String type = parts[parts.length - 1];
                    if ("bool".equals(type) || "BOOLEAN".equals(type)) {
                        String boolValue = parts[0];
                        return ("true".equals(boolValue) || "1".equals(boolValue)) ?
                                "iconst_1" + NL : "iconst_0" + NL;
                    } else if ("i32".equals(type) || "INT32".equals(type)) {
                        value = parts[0];
                    }
                }
            }

            // Handle integer literals with optimal bytecode
            try {
                int intValue = Integer.parseInt(value);

                return switch (intValue) {
                    case -1 -> "iconst_m1" + NL;
                    case 0 -> "iconst_0" + NL;
                    case 1 -> "iconst_1" + NL;
                    case 2 -> "iconst_2" + NL;
                    case 3 -> "iconst_3" + NL;
                    case 4 -> "iconst_4" + NL;
                    case 5 -> "iconst_5" + NL;
                    default -> {
                        // Use most efficient instruction for the value range
                        if (intValue >= -128 && intValue <= 127) {
                            yield "bipush " + intValue + NL;  // 1-byte operand
                        } else if (intValue >= -32768 && intValue <= 32767) {
                            yield "sipush " + intValue + NL;  // 2-byte operand
                        } else {
                            yield "ldc " + intValue + NL;     // constant pool
                        }
                    }
                };
            } catch (NumberFormatException e) {
                // Non-integer literal, use constant pool
                return "ldc " + literal.getLiteral() + NL;
            }
        } catch (Exception e) {
            throw new RuntimeException("Error generating literal: " + literal + " - " + e.getMessage(), e);
        }
    }

    public String generateOperand(Operand operand) {
        try {
            var varTable = mainGenerator.getCurrentMethod().getVarTable();
            if (!varTable.containsKey(operand.getName())) {
                throw new RuntimeException("Variable not found in symbol table: " + operand.getName());
            }

            var reg = varTable.get(operand.getName());
            var type = operand.getType();
            int regNum = reg.getVirtualReg();

            // Generate load instruction based on type
            if (type instanceof BuiltinType builtinType) {
                switch (builtinType.getKind()) {
                    case INT32:
                    case BOOLEAN:
                        // Use optimized form for registers 0-3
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
        } catch (Exception e) {
            throw new RuntimeException("Error generating operand: " + operand + " - " + e.getMessage(), e);
        }
    }

    public String generateReturn(ReturnInstruction returnInst) {
        try {
            var code = new StringBuilder();

            if (returnInst.hasReturnValue()) {
                Element value = returnInst.getOperand().orElseThrow(() ->
                        new RuntimeException("Expected return value but none was present.")
                );
                code.append(mainGenerator.apply(value));

                // Choose return instruction based on return type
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
                // Void return
                code.append("return").append(NL);
            }

            return code.toString();
        } catch (Exception e) {
            throw new RuntimeException("Error generating return: " + returnInst + " - " + e.getMessage(), e);
        }
    }

    public String generateSingleOpCond(SingleOpCondInstruction cond) {
        try {
            Instruction condition = cond.getCondition();

            // Optimize constant conditions
            if (condition instanceof SingleOpInstruction singleOp) {
                Element operand = singleOp.getSingleOperand();
                if (operand instanceof LiteralElement literal) {
                    String value = literal.getLiteral();

                    if (value.equals("1.BOOLEAN") || value.equals("true")) {
                        return "goto " + cond.getLabel() + NL;  // Always jump
                    } else if (value.equals("0.BOOLEAN") || value.equals("false")) {
                        return "";  // Never jump
                    }
                }
            }

            // Standard conditional jump (jump if not zero)
            return mainGenerator.apply(condition) + "ifne " + cond.getLabel() + NL;
        } catch (Exception e) {
            throw new RuntimeException("Error generating single op cond: " + cond + " - " + e.getMessage(), e);
        }
    }

    public String generateGoto(GotoInstruction jump) {
        return "goto " + jump.getLabel() + NL;
    }

    public String generateOpCond(OpCondInstruction cond) {
        try {
            StringBuilder code = new StringBuilder();
            Instruction condition = cond.getCondition();

            // Optimize constant conditions
            if (condition instanceof SingleOpInstruction singleOp) {
                Element operand = singleOp.getSingleOperand();
                if (operand instanceof LiteralElement literal) {
                    String value = literal.getLiteral();

                    if (value.equals("1.bool") || value.equals("true")) {
                        return "goto " + cond.getLabel() + NL;
                    } else if (value.equals("0.bool") || value.equals("false")) {
                        return "";
                    }
                }
            }

            // Handle binary comparison operations
            if (condition instanceof BinaryOpInstruction binOp) {
                var opType = binOp.getOperation().getOpType();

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

                // Handle equality/inequality with boolean literals
                if (opType == OperationType.EQ || opType == OperationType.NEQ) {
                    if (binOp.getRightOperand() instanceof LiteralElement rightLit) {
                        String literal = rightLit.getLiteral();
                        if ("true".equals(literal) || "1".equals(literal) ||
                                "false".equals(literal) || "0".equals(literal)) {

                            code.append(mainGenerator.apply(binOp.getLeftOperand()));

                            boolean isTrue = "true".equals(literal) || "1".equals(literal);
                            boolean isEquals = opType == OperationType.EQ;

                            // Choose appropriate branch instruction
                            if ((isTrue && isEquals) || (!isTrue && !isEquals)) {
                                code.append("ifne ").append(cond.getLabel()).append(NL);
                            } else {
                                code.append("ifeq ").append(cond.getLabel()).append(NL);
                            }
                            return code.toString();
                        }
                    }
                }

                // Default: evaluate condition and jump if true
                code.append(mainGenerator.apply(binOp));
                code.append("ifne ").append(cond.getLabel()).append(NL);
                return code.toString();
            }

            throw new UnsupportedOperationException(
                    "OpCondInstruction not supported for condition type: " + condition.getClass());
        } catch (Exception e) {
            throw new RuntimeException("Error generating op cond: " + cond + " - " + e.getMessage(), e);
        }
    }

    public String generateNew(NewInstruction newInst) {
        try {
            Type returnType = newInst.getReturnType();

            // Handle array creation
            if (returnType instanceof ArrayType arrayType) {
                Type elementType = arrayType.getElementType();

                var code = new StringBuilder();
                // Generate size arguments
                for (Element arg : newInst.getArguments()) {
                    code.append(mainGenerator.apply(arg));
                }

                if (elementType instanceof BuiltinType builtinType) {
                    // Primitive array creation
                    String primitiveCode = switch (builtinType.getKind()) {
                        case INT32 -> "int";
                        case BOOLEAN -> "boolean";
                        default -> throw new NotImplementedException("Array type: " + builtinType.getKind());
                    };
                    code.append("newarray ").append(primitiveCode).append(NL);
                } else {
                    // Object array creation
                    String jasminType = types.getJasminType(elementType);
                    if (jasminType.startsWith("L") && jasminType.endsWith(";")) {
                        jasminType = jasminType.substring(1, jasminType.length() - 1);
                    }
                    code.append("anewarray ").append(jasminType).append(NL);
                }

                return code.toString();
            } else {
                // Object creation
                String jasminClassName = extractClassName(returnType.toString());
                return "new " + jasminClassName + NL;
            }
        } catch (Exception e) {
            throw new RuntimeException("Error generating new: " + newInst + " - " + e.getMessage(), e);
        }
    }

    public String generatePutField(PutFieldInstruction putField) {
        try {
            StringBuilder code = new StringBuilder();

            // Load object reference and value to store
            code.append(mainGenerator.apply(putField.getObject()));
            code.append(mainGenerator.apply(putField.getValue()));

            // Extract field information
            String className = extractClassName(putField.getObject().getType().toString());
            String fieldName = putField.getField().getName();
            String jasminType = types.getJasminType(putField.getValue().getType());

            // Generate putfield instruction
            code.append("putfield ")
                    .append(className).append("/")
                    .append(fieldName).append(" ")
                    .append(jasminType).append(NL);

            return code.toString();
        } catch (Exception e) {
            throw new RuntimeException("Error generating putfield: " + putField + " - " + e.getMessage(), e);
        }
    }

    public String generateGetField(GetFieldInstruction getField) {
        try {
            StringBuilder code = new StringBuilder();

            // Load object reference
            code.append(mainGenerator.apply(getField.getObject()));

            // Extract field information
            String className = extractClassName(getField.getObject().getType().toString());
            String fieldName = getField.getField().getName();
            String jasminType = types.getJasminType(getField.getFieldType());

            // Generate getfield instruction
            code.append("getfield ")
                    .append(className).append("/")
                    .append(fieldName).append(" ")
                    .append(jasminType).append(NL);

            return code.toString();
        } catch (Exception e) {
            throw new RuntimeException("Error generating getfield: " + getField + " - " + e.getMessage(), e);
        }
    }

    public String generateArrayLength(ArrayLengthInstruction arrayLength) {
        try {
            StringBuilder code = new StringBuilder();
            // Load array reference and get its length
            code.append(mainGenerator.apply(arrayLength.getCaller()));
            code.append("arraylength").append(NL);
            return code.toString();
        } catch (Exception e) {
            throw new RuntimeException("Error generating array length: " + arrayLength + " - " + e.getMessage(), e);
        }
    }

    public String generateInvokeSpecial(InvokeSpecialInstruction invoke) {
        try {
            StringBuilder code = new StringBuilder();

            // Load object reference (this)
            code.append(mainGenerator.apply(invoke.getCaller()));

            // Load method arguments
            for (Element arg : invoke.getArguments()) {
                code.append(mainGenerator.apply(arg));
            }

            // Determine class name
            String className = invoke.getSuperClass()
                    .orElse(invoke.getCaller().getType().toString());
            className = extractClassName(className);

            String methodName = extractMethodName(invoke.getMethodName());

            // Build parameter type signature
            StringBuilder paramTypes = new StringBuilder();
            for (Element arg : invoke.getArguments()) {
                paramTypes.append(types.getJasminType(arg.getType()));
            }

            String returnType = types.getJasminType(invoke.getReturnType());
            String methodSignature = "(" + paramTypes + ")" + returnType;

            // Generate invokespecial instruction (for constructors and super calls)
            code.append("invokespecial ")
                    .append(className).append("/")
                    .append(methodName)
                    .append(methodSignature).append(NL);

            return code.toString();
        } catch (Exception e) {
            throw new RuntimeException("Error generating invokespecial: " + invoke + " - " + e.getMessage(), e);
        }
    }

    public String generateInvokeVirtual(InvokeVirtualInstruction invoke) {
        try {
            StringBuilder code = new StringBuilder();

            // Load object reference
            code.append(mainGenerator.apply(invoke.getCaller()));

            // Load method arguments
            for (Element arg : invoke.getArguments()) {
                code.append(mainGenerator.apply(arg));
            }

            String methodName = extractMethodName(invoke.getMethodName());
            String className = extractClassName(invoke.getCaller().getType().toString());
            String returnType = types.getJasminType(invoke.getReturnType());

            // Build parameter type signature
            StringBuilder paramTypes = new StringBuilder();
            for (Element arg : invoke.getArguments()) {
                paramTypes.append(types.getJasminType(arg.getType()));
            }

            String methodSignature = "(" + paramTypes + ")" + returnType;

            // Generate invokevirtual instruction (for instance method calls)
            code.append("invokevirtual ")
                    .append(className).append("/")
                    .append(methodName)
                    .append(methodSignature).append(NL);

            return code.toString();
        } catch (Exception e) {
            throw new RuntimeException("Error generating invokevirtual: " + invoke + " - " + e.getMessage(), e);
        }
    }

    public String generateInvokeStatic(InvokeStaticInstruction invoke) {
        try {
            StringBuilder code = new StringBuilder();

            // Load method arguments (no object reference for static calls)
            for (Element arg : invoke.getArguments()) {
                code.append(mainGenerator.apply(arg));
            }

            String methodName = extractMethodName(invoke.getMethodName());
            String className = determineStaticClassName(invoke, methodName);

            // Build parameter type signature
            StringBuilder paramTypes = new StringBuilder();
            for (Element arg : invoke.getArguments()) {
                paramTypes.append(types.getJasminType(arg.getType()));
            }

            String returnType = types.getJasminType(invoke.getReturnType());
            String methodSignature = "(" + paramTypes + ")" + returnType;

            // Generate invokestatic instruction
            code.append("invokestatic ")
                    .append(className).append("/")
                    .append(methodName)
                    .append(methodSignature).append(NL);

            return code.toString();
        } catch (Exception e) {
            throw new RuntimeException("Error generating invokestatic: " + invoke + " - " + e.getMessage(), e);
        }
    }

    // Extract method name from various element formats
    private String extractMethodName(Element methodNameElement) {
        if (methodNameElement instanceof LiteralElement lit) {
            String literal = lit.getLiteral();
            if (literal.contains(".")) {
                return literal.substring(0, literal.indexOf("."));
            }
            return literal;
        } else {
            String fullName = methodNameElement.toString();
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

    // Determine class name for static method calls
    private String determineStaticClassName(InvokeStaticInstruction invoke, String methodName) {
        // Handle special I/O classes
        if (methodName.equals("printResult")) {
            return "ioPlus";
        }

        if (methodName.equals("print") || methodName.equals("println")) {
            return "io";
        }

        // Extract class name from caller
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

    // Extract class name from type string, handling various formats
    private String extractClassName(String typeString) {
        String className = typeString;

        if (className.startsWith("THIS(") && className.endsWith(")")) {
            className = className.substring(5, className.length() - 1);
        }
        else if (className.startsWith("OBJECTREF(") && className.endsWith(")")) {
            className = className.substring(10, className.length() - 1);
        }

        return className.replace('.', '/');
    }
}