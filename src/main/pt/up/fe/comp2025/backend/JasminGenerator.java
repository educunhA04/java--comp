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
        generators.put(NewInstruction.class, this::generateNew);
        generators.put(PutFieldInstruction.class, this::generatePutField);
        generators.put(InvokeVirtualInstruction.class, this::generateInvokeVirtual);
        generators.put(GetFieldInstruction.class, this::generateGetField);
        generators.put(InvokeSpecialInstruction.class, this::generateInvokeSpecial);
        generators.put(InvokeStaticInstruction.class, this::generateInvokeStatic);
        generators.put(ArrayLengthInstruction.class, this::generateArrayLength);
        generators.put(OpCondInstruction.class, this::generateOpCond);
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

        // Support for 'extends' - check if class has a superclass
        var fullSuperClass = "java/lang/Object";
        if (classUnit.getSuperClass() != null && !classUnit.getSuperClass().isEmpty()) {
            fullSuperClass = classUnit.getSuperClass().replace('.', '/');
        }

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

        if (method.isStaticMethod()) {
            modifier += "static ";
        }

        var methodName = method.getMethodName();

        // Get parameter types and return type using JasminUtils
        var params = method.getParams().stream()
                .map(p -> types.getJasminType(p.getType()))
                .collect(Collectors.joining());

        var returnType = types.getJasminType(method.getReturnType());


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
        // Simple approach: analyze the generated Jasmin code directly
        int current = 0;
        int max = 0;

        // Generate all instruction code first
        StringBuilder allCode = new StringBuilder();
        for (var inst : method.getInstructions()) {
            allCode.append(apply(inst));
        }

        // Analyze each line of generated Jasmin code
        String[] lines = allCode.toString().split("\\n");
        for (String line : lines) {
            line = line.trim();
            if (line.isEmpty() || line.endsWith(":")) continue; // Skip empty lines and labels

            // Instructions that push to stack
            if (line.startsWith("iconst") || line.startsWith("bipush") ||
                    line.startsWith("sipush") || line.startsWith("ldc") ||
                    line.startsWith("iload") || line.startsWith("aload")) {
                current++;
            }
            // Instructions that pop from stack
            else if (line.startsWith("istore") || line.startsWith("astore")) {
                current--;
            }
            // Binary operations (pop 2, push 1)
            else if (line.startsWith("iadd") || line.startsWith("isub") ||
                    line.startsWith("imul") || line.startsWith("idiv")) {
                current--;
            }
            // Comparisons that pop 2
            else if (line.startsWith("if_icmp")) {
                current -= 2;
            }
            // Comparisons that pop 1
            else if (line.startsWith("ifeq") || line.startsWith("ifne") ||
                    line.startsWith("iflt") || line.startsWith("ifge") ||
                    line.startsWith("ifgt") || line.startsWith("ifle")) {
                current--;
            }
            // Method calls
            else if (line.startsWith("invokestatic")) {
                // Count parameters from method signature
                if (line.contains("(I)V")) current--; // 1 int parameter
                else if (line.contains("()V")) ; // no parameters
                // Add more parameter patterns as needed
            }
            else if (line.startsWith("invokevirtual") || line.startsWith("invokespecial")) {
                current--; // At minimum, consumes the object reference
                if (line.contains("(I)V")) current--; // Plus 1 int parameter
                // Add more parameter patterns as needed
            }
            // Return instructions
            else if (line.startsWith("return") || line.startsWith("ireturn")) {
                if (line.startsWith("ireturn")) current--; // Pop return value
                current = 0; // Stack should be empty after return
            }

            max = Math.max(max, current);

            // Reset on basic block boundaries (after goto/return/conditional jumps)
            if (line.startsWith("goto") || line.startsWith("return") ||
                    line.startsWith("ireturn") || line.startsWith("if")) {
                current = 0;
            }
        }

        return Math.max(max, 1); // At least 1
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

        // Support for different types, not just int
        var type = operand.getType();
        int regNum = reg.getVirtualReg();

        if (type instanceof org.specs.comp.ollir.type.BuiltinType builtinType) {
            switch (builtinType.getKind()) {
                case INT32:
                case BOOLEAN:
                    if (regNum >= 0 && regNum <= 3) {
                        code.append("istore_").append(regNum).append(NL);
                    } else {
                        code.append("istore ").append(regNum).append(NL);
                    }
                    break;
                case STRING:
                    if (regNum >= 0 && regNum <= 3) {
                        code.append("astore_").append(regNum).append(NL);
                    } else {
                        code.append("astore ").append(regNum).append(NL);
                    }
                    break;
                default:
                    throw new NotImplementedException("Store for type: " + builtinType.getKind());
            }
        } else if (type instanceof org.specs.comp.ollir.type.ClassType ||
                type instanceof org.specs.comp.ollir.type.ArrayType) {
            // Objects and arrays use astore
            if (regNum >= 0 && regNum <= 3) {
                code.append("astore_").append(regNum).append(NL);
            } else {
                code.append("astore ").append(regNum).append(NL);
            }
        } else {
            throw new NotImplementedException("Store for type: " + type.getClass());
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

        // Support for different types, not just int
        var type = operand.getType();
        int regNum = reg.getVirtualReg();

        if (type instanceof org.specs.comp.ollir.type.BuiltinType builtinType) {
            switch (builtinType.getKind()) {
                case INT32:
                case BOOLEAN:
                    if (regNum >= 0 && regNum <= 3) {
                        return "iload_" + regNum + NL;
                    }
                    return "iload " + regNum + NL;
                case STRING:
                    if (regNum >= 0 && regNum <= 3) {
                        return "aload_" + regNum + NL;
                    }
                    return "aload " + regNum + NL;
                default:
                    throw new NotImplementedException("Load for type: " + builtinType.getKind());
            }
        } else if (type instanceof org.specs.comp.ollir.type.ClassType ||
                type instanceof org.specs.comp.ollir.type.ArrayType) {
            // Objects and arrays use aload
            if (regNum >= 0 && regNum <= 3) {
                return "aload_" + regNum + NL;
            }
            return "aload " + regNum + NL;
        } else {
            throw new NotImplementedException("Load for type: " + type.getClass());
        }
    }

    private String generateBinaryOp(BinaryOpInstruction binaryOp) {
        var code = new StringBuilder();

        var opType = binaryOp.getOperation().getOpType();
        // Handle logical AND with short-circuit evaluation
        if (opType == OperationType.AND) {
            String falseLabel = "AND_FALSE_" + System.nanoTime();
            String endLabel = "AND_END_" + System.nanoTime();

            // Evaluate left operand
            code.append(apply(binaryOp.getLeftOperand()));
            // If left is false (0), jump to false result
            code.append("ifeq ").append(falseLabel).append(NL);

            // Evaluate right operand
            code.append(apply(binaryOp.getRightOperand()));
            // If right is false, jump to false result
            code.append("ifeq ").append(falseLabel).append(NL);

            // Both true - push 1 and jump to end
            code.append("iconst_1").append(NL);
            code.append("goto ").append(endLabel).append(NL);

            // False result
            code.append(falseLabel).append(":").append(NL);
            code.append("iconst_0").append(NL);

            code.append(endLabel).append(":").append(NL);
            return code.toString();
        }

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
            default -> throw new NotImplementedException(opType);
        };

        code.append(typePrefix).append(op).append(NL);
        return code.toString();
    }

    private String generateReturn(ReturnInstruction returnInst) {
        var code = new StringBuilder();

        if (returnInst.hasReturnValue()) {
            Element value = returnInst.getOperand().orElseThrow(() ->
                    new RuntimeException("Expected return value but none was present.")
            );
            code.append(apply(value));
            code.append("ireturn").append(NL);
        } else {
            code.append("return").append(NL);
        }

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

    private String generateNew(NewInstruction newInst) {
        StringBuilder code = new StringBuilder();

        String classType = newInst.getReturnType().toString();

        String jasminClassName = classType.replace('.', '/');

        code.append("new ").append(jasminClassName).append("\n");
        code.append("dup\n");
        code.append("invokespecial ").append(jasminClassName).append("/<init>()V\n");

        return code.toString();
    }

    private String generatePutField(PutFieldInstruction putField) {
        StringBuilder code = new StringBuilder();

        // Obtém os operandos
        var objectOperand = putField.getObject();  // Operand - o objeto onde está o campo
        var fieldOperand = putField.getField();    // Operand - o campo (nome do campo)
        var valueElement = putField.getValue();    // Element - o valor a ser armazenado

        // Gera código para carregar o objeto na stack
        code.append(apply(objectOperand));

        // Gera código para carregar o valor na stack
        code.append(apply(valueElement));

        // Obtém o nome da classe do objeto e converte para formato Jasmin (com barras)
        String className = objectOperand.getType().toString().replace('.', '/');

        // Obtém o nome do campo, que está no fieldOperand
        // fieldOperand é um Operand, para obter o nome:
        String fieldName = fieldOperand.getName();

        // Obtém o tipo Jasmin do valor que será armazenado
        String jasminType = types.getJasminType(valueElement.getType());

        // Monta a instrução putfield
        code.append("putfield ")
                .append(className)
                .append("/")
                .append(fieldName)
                .append(" ")
                .append(jasminType)
                .append(NL);

        return code.toString();
    }

    private String generateInvokeVirtual(InvokeVirtualInstruction invoke) {
        StringBuilder code = new StringBuilder();

        // Exemplo: carregar o objeto que chama o método (caller)
        code.append(apply(invoke.getCaller()));

        // Carregar os argumentos na stack
        for (Element arg : invoke.getArguments()) {
            code.append(apply(arg));
        }

        // Obter o nome do método
        String methodName = invoke.getMethodName().toString();  // pode precisar formatar

        // Obter o tipo da classe do caller para o invokevirtual
        String className = invoke.getCaller().getType().toString().replace('.', '/');

        // Obter o tipo de retorno para a assinatura
        String returnType = types.getJasminType(invoke.getReturnType());

        // Obter os tipos dos argumentos para a assinatura
        StringBuilder paramTypes = new StringBuilder();
        for (Element arg : invoke.getArguments()) {
            paramTypes.append(types.getJasminType(arg.getType()));
        }

        // Montar assinatura do método para invokevirtual
        String methodSignature = "(" + paramTypes + ")" + returnType;

        // Gerar a instrução invokevirtual
        code.append("invokevirtual ").append(className)
                .append("/").append(methodName)
                .append(methodSignature).append("\n");

        return code.toString();
    }

    private String generateGetField(GetFieldInstruction getField) {
        StringBuilder code = new StringBuilder();

        // Carrega o objeto na stack
        code.append(apply(getField.getObject()));

        // Obter nome da classe do objeto (formato Jasmin)
        String className = getField.getObject().getType().toString().replace('.', '/');

        // Obter nome do campo
        String fieldName = getField.getField().getName();

        // Obter tipo Jasmin do campo
        String jasminType = types.getJasminType(getField.getFieldType()
        );

        // Gera a instrução getfield
        code.append("getfield ")
                .append(className)
                .append("/")
                .append(fieldName)
                .append(" ")
                .append(jasminType)
                .append(NL);

        return code.toString();
    }

    private String generateInvokeSpecial(InvokeSpecialInstruction invoke) {
        StringBuilder code = new StringBuilder();

        // Carrega o objeto (caller)
        code.append(apply(invoke.getCaller()));

        // Carrega os argumentos
        for (Element arg : invoke.getArguments()) {
            code.append(apply(arg));
        }

        // Nome da classe onde está o método
        String className = invoke.getSuperClass()
                .orElse(invoke.getCaller().getType().toString())
                .replace('.', '/');

        // Nome do método
        String methodName = invoke.getMethodName().toString();

        // Assinatura dos argumentos
        StringBuilder paramTypes = new StringBuilder();
        for (Element arg : invoke.getArguments()) {
            paramTypes.append(types.getJasminType(arg.getType()));
        }

        // Tipo de retorno
        String returnType = types.getJasminType(invoke.getReturnType());

        // Monta assinatura
        String methodSignature = "(" + paramTypes + ")" + returnType;

        // Gera instrução invokespecial
        code.append("invokespecial ")
                .append(className).append("/")
                .append(methodName)
                .append(methodSignature).append("\n");

        return code.toString();
    }

    private String generateInvokeStatic(InvokeStaticInstruction invoke) {
        StringBuilder code = new StringBuilder();

        // Carregar os argumentos para a stack
        for (Element arg : invoke.getArguments()) {
            code.append(apply(arg));
        }

        // Extract method name properly
        String methodName;
        var methodNameElement = invoke.getMethodName();

        if (methodNameElement instanceof LiteralElement lit) {
            // Extract just the method name from the literal
            String literal = lit.getLiteral();
            // Handle cases like "print.STRING" -> "print"
            if (literal.contains(".")) {
                methodName = literal.substring(0, literal.indexOf("."));
            } else {
                methodName = literal;
            }
        } else {
            // Fallback to toString and try to parse it
            String fullName = methodNameElement.toString();
            // Parse "LiteralElement: print.STRING" -> "print"
            if (fullName.contains(": ") && fullName.contains(".")) {
                String afterColon = fullName.substring(fullName.indexOf(": ") + 2);
                methodName = afterColon.substring(0, afterColon.indexOf("."));
            } else if (fullName.contains(": ")) {
                methodName = fullName.substring(fullName.indexOf(": ") + 2);
            } else {
                methodName = fullName;
            }
        }

        // Nome da classe onde está o método (estático)
        String className;

        // Check if this is an io method call
        if (methodName.equals("print") || methodName.equals("println")) {
            className = "io";
        } else {
            // For other static methods, get the class from the caller
            if (invoke.getCaller() instanceof LiteralElement lit) {
                // Extract class name from literal, handling the CLASS(...) format
                String literal = lit.getLiteral();
                if (literal.startsWith("CLASS(") && literal.endsWith(")")) {
                    className = literal.substring(6, literal.length() - 1).replace('.', '/');
                } else {
                    className = literal.replace('.', '/');
                }
            } else {
                className = invoke.getCaller().getType().toString().replace('.', '/');
            }
        }

        // Tipos dos argumentos
        StringBuilder paramTypes = new StringBuilder();
        for (Element arg : invoke.getArguments()) {
            paramTypes.append(types.getJasminType(arg.getType()));
        }

        // Tipo de retorno
        String returnType = types.getJasminType(invoke.getReturnType());

        // Assinatura completa
        String methodSignature = "(" + paramTypes + ")" + returnType;

        // Generate the invokestatic instruction
        code.append("invokestatic ")
                .append(className).append("/")
                .append(methodName)
                .append(methodSignature).append("\n");

        return code.toString();
    }

    private String generateArrayLength(ArrayLengthInstruction arrayLength) {
        StringBuilder code = new StringBuilder();

        // Carrega o array na stack
        code.append(apply(arrayLength.getCaller()));

        // Instrução Jasmin que obtém o tamanho do array
        code.append("arraylength").append(NL);

        return code.toString();
    }

    private String generateOpCond(OpCondInstruction cond) {
        StringBuilder code = new StringBuilder();

        // Gera a condição (geralmente BinaryOpInstruction com comparação)
        Instruction condition = cond.getCondition();

        if (condition instanceof BinaryOpInstruction binOp) {
            // Gera os dois operandos
            code.append(apply(binOp.getLeftOperand()));
            code.append(apply(binOp.getRightOperand()));

            // Escolhe o opcode Jasmin com base no tipo de operação
            String jump = switch (binOp.getOperation().getOpType()) {
                case LTH -> "if_icmplt";
                case GTH -> "if_icmpgt";
                case EQ  -> "if_icmpeq";
                case NEQ -> "if_icmpne";
                case LTE -> "if_icmple";
                case GTE -> "if_icmpge";
                default -> throw new UnsupportedOperationException("Unsupported conditional operation: " + binOp.getOperation().getOpType());
            };

            code.append(jump).append(" ").append(cond.getLabel()).append(NL);
            return code.toString();
        }

        throw new UnsupportedOperationException("OpCondInstruction not based on BinaryOpInstruction: " + condition.getClass());
    }

}