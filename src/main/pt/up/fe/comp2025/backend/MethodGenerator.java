package pt.up.fe.comp2025.backend;

import org.specs.comp.ollir.Method;
import pt.up.fe.specs.util.utilities.StringLines;

import java.util.stream.Collectors;

/**
 * Handles generation of method-level Jasmin code including method signatures,
 * limits calculation, stack analysis, and instruction coordination.
 */
public class MethodGenerator {

    private static final String NL = "\n";
    private static final String TAB = "   ";

    private final JasminGenerator mainGenerator;
    private final JasminUtils types;

    public MethodGenerator(JasminGenerator mainGenerator, JasminUtils types) {
        this.mainGenerator = mainGenerator;
        this.types = types;
    }

    public String generate(Method method) {
        // Set current method in main generator
        mainGenerator.setCurrentMethod(method);

        var code = new StringBuilder();

        // Generate method signature
        code.append(generateMethodSignature(method));

        // Add limits
        code.append(generateLimits(method));

        // Generate instructions
        for (var inst : method.getInstructions()) {
            var instCode = StringLines.getLines(mainGenerator.apply(inst)).stream()
                    .collect(Collectors.joining(NL + TAB, TAB, NL));
            code.append(instCode);
        }

        code.append(".end method\n");

        // Unset method
        mainGenerator.setCurrentMethod(null);

        return code.toString();
    }

    private String generateMethodSignature(Method method) {
        var code = new StringBuilder();

        // Calculate modifier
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

        return code.toString();
    }

    private String generateLimits(Method method) {
        var code = new StringBuilder();

        // Calculate stack limit using built-in stack analysis
        int limitStack = estimateStackSize(method);
        code.append(TAB).append(".limit stack ").append(limitStack).append(NL);

        // Calculate locals limit
        int maxLocal = 0;
        for (var entry : method.getVarTable().values()) {
            int reg = entry.getVirtualReg();
            if (reg > maxLocal) maxLocal = reg;
        }
        int limitLocals = maxLocal + 1;
        code.append(TAB).append(".limit locals ").append(limitLocals).append(NL);

        return code.toString();
    }

    // Stack Analysis Methods (integrated from StackAnalyzer)
    private int estimateStackSize(Method method) {
        // Simple approach: analyze the generated Jasmin code directly
        int current = 0;
        int max = 0;

        // Generate all instruction code first
        StringBuilder allCode = new StringBuilder();
        for (var inst : method.getInstructions()) {
            allCode.append(mainGenerator.apply(inst));
        }

        // Analyze each line of generated Jasmin code
        String[] lines = allCode.toString().split("\\n");
        for (String line : lines) {
            line = line.trim();
            if (line.isEmpty() || line.endsWith(":")) continue; // Skip empty lines and labels

            current = analyzeInstruction(line, current);
            max = Math.max(max, current);

            // Reset on basic block boundaries (after goto/return/conditional jumps)
            if (isBlockTerminator(line)) {
                current = 0;
            }
        }

        return Math.max(max, 1); // At least 1
    }

    private int analyzeInstruction(String line, int current) {
        // Instructions that push to stack
        if (isPushInstruction(line)) {
            current++;
        }
        // Instructions that pop from stack
        else if (isPopInstruction(line)) {
            current--;
        }
        // Binary operations (pop 2, push 1)
        else if (isBinaryOperation(line)) {
            current--;
        }
        // Comparisons that pop 2
        else if (isTwoOperandComparison(line)) {
            current -= 2;
        }
        // Comparisons that pop 1
        else if (isOneOperandComparison(line)) {
            current--;
        }
        // Method calls
        else if (line.startsWith("invokestatic")) {
            current = handleStaticMethodCall(line, current);
        }
        else if (line.startsWith("invokevirtual") || line.startsWith("invokespecial")) {
            current = handleInstanceMethodCall(line, current);
        }
        // Return instructions
        else if (isReturnInstruction(line)) {
            current = handleReturn(line, current);
        }

        return current;
    }

    private boolean isPushInstruction(String line) {
        return line.startsWith("iconst") || line.startsWith("bipush") ||
                line.startsWith("sipush") || line.startsWith("ldc") ||
                line.startsWith("iload") || line.startsWith("aload");
    }

    private boolean isPopInstruction(String line) {
        return line.startsWith("istore") || line.startsWith("astore");
    }

    private boolean isBinaryOperation(String line) {
        return line.startsWith("iadd") || line.startsWith("isub") ||
                line.startsWith("imul") || line.startsWith("idiv");
    }

    private boolean isTwoOperandComparison(String line) {
        return line.startsWith("if_icmp");
    }

    private boolean isOneOperandComparison(String line) {
        return line.startsWith("ifeq") || line.startsWith("ifne") ||
                line.startsWith("iflt") || line.startsWith("ifge") ||
                line.startsWith("ifgt") || line.startsWith("ifle");
    }

    private boolean isReturnInstruction(String line) {
        return line.startsWith("return") || line.startsWith("ireturn");
    }

    private boolean isBlockTerminator(String line) {
        return line.startsWith("goto") || line.startsWith("return") ||
                line.startsWith("ireturn") || line.startsWith("if");
    }

    private int handleStaticMethodCall(String line, int current) {
        // Count parameters from method signature
        if (line.contains("(I)V")) current--; // 1 int parameter
        else if (line.contains("()V")) ; // no parameters
        // Add more parameter patterns as needed
        return current;
    }

    private int handleInstanceMethodCall(String line, int current) {
        current--; // At minimum, consumes the object reference
        if (line.contains("(I)V")) current--; // Plus 1 int parameter
        // Add more parameter patterns as needed
        return current;
    }

    private int handleReturn(String line, int current) {
        if (line.startsWith("ireturn")) current--; // Pop return value
        return 0; // Stack should be empty after return
    }
}