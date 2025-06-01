package pt.up.fe.comp2025.backend;

import org.specs.comp.ollir.Method;
import pt.up.fe.specs.util.utilities.StringLines;


import java.util.stream.Collectors;

/**
 * Handles generation of method-level Jasmin code including method signatures,
 * limits calculation, stack analysis, and instruction coordination.
 * Fixed to properly handle label generation.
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
            // DEBUG: Print every instruction
            System.out.println("Processing: " + inst.getClass().getSimpleName() + " -> " + inst);

            // Check if instruction has labels
            for (String label : method.getLabels(inst)) {
                code.append(label).append(":").append(NL);
            }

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

        // Calculate stack limit using improved stack analysis
        int limitStack = estimateStackSize(method);
        code.append(TAB).append(".limit stack ").append(limitStack).append(NL);

        // Calculate locals limit
        // Calculate locals limit - FIXED
        int maxLocal = 0;
        for (var entry : method.getVarTable().values()) {
            int reg = entry.getVirtualReg();
            if (reg > maxLocal) maxLocal = reg;
        }

        // Add 1 for this pointer in non-static methods
        int limitLocals = maxLocal + 1;
        if (!method.isStaticMethod()) {
            limitLocals = Math.max(limitLocals, maxLocal + 1); // Ensure space for 'this'
        }
        code.append(TAB).append(".limit locals ").append(limitLocals).append(NL);

        return code.toString();
    }

    // Improved Stack Analysis Methods
    private int estimateStackSize(Method method) {
        int max = 1; // Start with a reasonable minimum

        // Generate all instruction code first to analyze
        StringBuilder allCode = new StringBuilder();
        for (var inst : method.getInstructions()) {
            allCode.append(mainGenerator.apply(inst));
        }

        String[] lines = allCode.toString().split("\\n");
        int current = 0;

        for (String line : lines) {
            line = line.trim();
            if (line.isEmpty()) continue;

            // Reset on labels (basic block boundaries)
            if (line.endsWith(":")) {
                current = 0;
                continue;
            }

            int stackChange = getStackChange(line);
            current += stackChange;

            // Ensure stack never goes negative
            current = Math.max(0, current);
            max = Math.max(max, current);

            // Reset after block terminators
            if (isBlockTerminator(line)) {
                current = 0;
            }
        }
        return Math.min(Math.max(max, 1), 10);

    }

    private int getStackChange(String instruction) {
        String inst = instruction.trim();

        // Constants and loads (push 1)
        if (inst.startsWith("iconst") || inst.startsWith("bipush") ||
                inst.startsWith("sipush") || inst.startsWith("ldc") ||
                inst.startsWith("iload") || inst.startsWith("aload")) {
            return 1;
        }

        // Stores (pop 1)
        if (inst.startsWith("istore") || inst.startsWith("astore")) {
            return -1;
        }

        // Binary arithmetic operations (pop 2, push 1)
        if (inst.startsWith("iadd") || inst.startsWith("isub") ||
                inst.startsWith("imul") || inst.startsWith("idiv")) {
            return -1;
        }

        // Array operations
        if (inst.equals("arraylength")) {
            return 0; // pop 1 array ref, push 1 length
        }

        if (inst.equals("iaload") || inst.equals("aaload")) {
            return -1; // pop 2 (array + index), push 1 (value)
        }

        if (inst.equals("iastore") || inst.equals("aastore")) {
            return -3; // pop 3 (array + index + value)
        }

        if (inst.startsWith("newarray") || inst.startsWith("anewarray")) {
            return 0; // pop 1 (size), push 1 (array ref)
        }

        // Two-operand comparisons (pop 2)
        if (inst.startsWith("if_icmp")) {
            return -2;
        }

        // One-operand comparisons and conditionals (pop 1)
        if (inst.startsWith("ifeq") || inst.startsWith("ifne") ||
                inst.startsWith("iflt") || inst.startsWith("ifge") ||
                inst.startsWith("ifgt") || inst.startsWith("ifle")) {
            return -1;
        }

        // Labels don't affect stack
        if (inst.endsWith(":")) {
            return 0;
        }

        // Return instructions
        if (inst.equals("return")) {
            return 0;
        }
        if (inst.equals("ireturn") || inst.equals("areturn")) {
            return -1;
        }

        // Method calls - analyze signature
        if (inst.startsWith("invokestatic") || inst.startsWith("invokevirtual") ||
                inst.startsWith("invokespecial")) {
            return getMethodCallStackChange(inst);
        }

        // Other instructions
        if (inst.startsWith("goto")) {
            return 0;
        }

        // Field operations
        if (inst.startsWith("getfield")) {
            return 0; // pop 1 object ref, push 1 field value
        }
        if (inst.startsWith("putfield")) {
            return -2; // pop object ref and value
        }

        // Object creation
        if (inst.startsWith("new")) {
            return 1; // push object reference
        }

        if (inst.equals("dup")) {
            return 1; // duplicate top stack value
        }

        // Default case - no stack change
        return 0;
    }

    private int getMethodCallStackChange(String instruction) {
        // Extract method signature to count parameters
        int parenStart = instruction.indexOf('(');
        int parenEnd = instruction.indexOf(')', parenStart);

        if (parenStart == -1 || parenEnd == -1) {
            return -1; // Conservative fallback
        }

        String signature = instruction.substring(parenStart + 1, parenEnd);
        int paramCount = countParameters(signature);

        // For non-static calls, also consume the object reference
        if (instruction.startsWith("invokevirtual") || instruction.startsWith("invokespecial")) {
            paramCount++; // Add 1 for object reference
        }

        // Determine return type
        String returnPart = instruction.substring(parenEnd + 1);
        boolean hasReturnValue = !returnPart.startsWith("V"); // V means void

        // Stack change = -paramCount + (hasReturnValue ? 1 : 0)
        return hasReturnValue ? -paramCount + 1 : -paramCount;
    }

    private int countParameters(String signature) {
        int count = 0;
        int i = 0;

        while (i < signature.length()) {
            char c = signature.charAt(i);

            if (c == 'I' || c == 'Z' || c == 'V') {
                // Primitive types
                count++;
                i++;
            } else if (c == 'L') {
                // Object type - find the semicolon
                while (i < signature.length() && signature.charAt(i) != ';') {
                    i++;
                }
                count++;
                i++; // Skip the semicolon
            } else if (c == '[') {
                // Array type - skip array brackets and count as one parameter
                while (i < signature.length() && signature.charAt(i) == '[') {
                    i++;
                }
                // Now handle the element type
                if (i < signature.length()) {
                    if (signature.charAt(i) == 'L') {
                        while (i < signature.length() && signature.charAt(i) != ';') {
                            i++;
                        }
                        i++; // Skip semicolon
                    } else {
                        i++; // Skip primitive type
                    }
                }
                count++;
            } else {
                i++; // Skip unknown characters
            }
        }

        return count;
    }

    private boolean isBlockTerminator(String line) {
        return line.startsWith("goto") || line.startsWith("return") ||
                line.startsWith("ireturn") || line.startsWith("areturn") ||
                line.startsWith("if");
    }
}