package pt.up.fe.comp2025.backend;

import org.specs.comp.ollir.Method;
import pt.up.fe.specs.util.utilities.StringLines;

import java.util.stream.Collectors;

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
        // Set context for instruction generation
        mainGenerator.setCurrentMethod(method);

        var code = new StringBuilder();

        // Generate method signature and limits
        code.append(generateMethodSignature(method));
        code.append(generateLimits(method));

        // Generate method body with labels and instructions
        for (var inst : method.getInstructions()) {
            // Add any labels that point to this instruction
            for (String label : method.getLabels(inst)) {
                code.append(label).append(":").append(NL);
            }

            // Generate instruction code with proper indentation
            var instCode = StringLines.getLines(mainGenerator.apply(inst)).stream()
                    .collect(Collectors.joining(NL + TAB, TAB, NL));
            code.append(instCode);
        }
        code.append(".end method\n");

        // Clear context
        mainGenerator.setCurrentMethod(null);

        return code.toString();
    }

    // Generate method signature with modifiers, name, and parameter/return types
    private String generateMethodSignature(Method method) {
        var code = new StringBuilder();

        var modifier = types.getModifier(method.getMethodAccessModifier());

        if (method.isStaticMethod()) {
            modifier += "static ";
        }

        var methodName = method.getMethodName();

        // Build parameter type signature
        var params = method.getParams().stream()
                .map(p -> types.getJasminType(p.getType()))
                .collect(Collectors.joining());

        var returnType = types.getJasminType(method.getReturnType());

        code.append("\n.method ").append(modifier)
                .append(methodName)
                .append("(" + params + ")" + returnType).append(NL);

        return code.toString();
    }

    // Generate stack and locals limits for the method
    private String generateLimits(Method method) {
        var code = new StringBuilder();

        // Estimate maximum stack size needed
        int limitStack = estimateStackSize(method);
        code.append(TAB).append(".limit stack ").append(limitStack).append(NL);

        // Calculate maximum local variable slots needed
        int maxLocal = 0;
        for (var entry : method.getVarTable().values()) {
            int reg = entry.getVirtualReg();
            if (reg > maxLocal) maxLocal = reg;
        }

        int limitLocals = maxLocal + 1;
        if (!method.isStaticMethod()) {
            // Non-static methods need slot 0 for 'this'
            limitLocals = Math.max(limitLocals, maxLocal + 1);
        }
        code.append(TAB).append(".limit locals ").append(limitLocals).append(NL);

        return code.toString();
    }

    // Estimate maximum stack depth by simulating instruction execution
    private int estimateStackSize(Method method) {
        int max = 1;

        // Generate all instruction code first
        StringBuilder allCode = new StringBuilder();
        for (var inst : method.getInstructions()) {
            allCode.append(mainGenerator.apply(inst));
        }

        String[] lines = allCode.toString().split("\\n");
        int current = 0;

        // Simulate stack changes for each instruction
        for (String line : lines) {
            line = line.trim();
            if (line.isEmpty()) continue;

            if (line.endsWith(":")) {
                // Label - reset stack depth estimation
                current = 0;
                continue;
            }

            int stackChange = getStackChange(line);
            current += stackChange;

            current = Math.max(0, current);  // Stack can't go negative
            max = Math.max(max, current);

            if (isBlockTerminator(line)) {
                current = 0;  // Reset after block terminators
            }
        }
        return Math.min(Math.max(max, 1), 10);  // Reasonable bounds
    }

    // Calculate stack depth change for a single instruction
    private int getStackChange(String instruction) {
        String inst = instruction.trim();

        // Instructions that push values onto stack
        if (inst.startsWith("iconst") || inst.startsWith("bipush") ||
                inst.startsWith("sipush") || inst.startsWith("ldc") ||
                inst.startsWith("iload") || inst.startsWith("aload")) {
            return 1;
        }

        // Instructions that pop values from stack
        if (inst.startsWith("istore") || inst.startsWith("astore")) {
            return -1;
        }

        // Arithmetic operations (pop 2, push 1)
        if (inst.startsWith("iadd") || inst.startsWith("isub") ||
                inst.startsWith("imul") || inst.startsWith("idiv")) {
            return -1;
        }

        // Array operations
        if (inst.equals("arraylength")) {
            return 0;  // pop array, push length
        }

        if (inst.equals("iaload") || inst.equals("aaload")) {
            return -1;  // pop array and index, push element
        }

        if (inst.equals("iastore") || inst.equals("aastore")) {
            return -3;  // pop array, index, and value
        }

        // Array creation
        if (inst.startsWith("newarray") || inst.startsWith("anewarray")) {
            return 0;  // pop size, push array
        }

        // Conditional branches
        if (inst.startsWith("if_icmp")) {
            return -2;  // pop two values for comparison
        }

        if (inst.startsWith("ifeq") || inst.startsWith("ifne") ||
                inst.startsWith("iflt") || inst.startsWith("ifge") ||
                inst.startsWith("ifgt") || inst.startsWith("ifle")) {
            return -1;  // pop one value for comparison
        }

        // Labels
        if (inst.endsWith(":")) {
            return 0;
        }

        // Return instructions
        if (inst.equals("return")) {
            return 0;
        }
        if (inst.equals("ireturn") || inst.equals("areturn")) {
            return -1;  // pop return value
        }

        // Method calls
        if (inst.startsWith("invokestatic") || inst.startsWith("invokevirtual") ||
                inst.startsWith("invokespecial")) {
            return getMethodCallStackChange(inst);
        }

        // Other instructions
        if (inst.startsWith("goto")) {
            return 0;
        }

        if (inst.startsWith("getfield")) {
            return 0;  // pop object, push field value
        }
        if (inst.startsWith("putfield")) {
            return -2;  // pop object and value
        }

        if (inst.startsWith("new")) {
            return 1;  // push new object reference
        }

        if (inst.equals("dup")) {
            return 1;  // duplicate top stack value
        }

        return 0;  // Default for unknown instructions
    }

    // Calculate stack change for method calls based on signature
    private int getMethodCallStackChange(String instruction) {
        int parenStart = instruction.indexOf('(');
        int parenEnd = instruction.indexOf(')', parenStart);

        if (parenStart == -1 || parenEnd == -1) {
            return -1;  // Default if signature parsing fails
        }

        String signature = instruction.substring(parenStart + 1, parenEnd);
        int paramCount = countParameters(signature);

        // Non-static methods also pop 'this' reference
        if (instruction.startsWith("invokevirtual") || instruction.startsWith("invokespecial")) {
            paramCount++;
        }

        // Check if method returns a value
        String returnPart = instruction.substring(parenEnd + 1);
        boolean hasReturnValue = !returnPart.startsWith("V");

        return hasReturnValue ? -paramCount + 1 : -paramCount;
    }

    // Count parameters in a method signature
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
                // Object type - skip until semicolon
                while (i < signature.length() && signature.charAt(i) != ';') {
                    i++;
                }
                count++;
                i++;
            } else if (c == '[') {
                // Array type - skip array indicators then handle element type
                while (i < signature.length() && signature.charAt(i) == '[') {
                    i++;
                }
                if (i < signature.length()) {
                    if (signature.charAt(i) == 'L') {
                        while (i < signature.length() && signature.charAt(i) != ';') {
                            i++;
                        }
                        i++;
                    } else {
                        i++;
                    }
                }
                count++;
            } else {
                i++;
            }
        }

        return count;
    }

    // Check if instruction terminates a basic block
    private boolean isBlockTerminator(String line) {
        return line.startsWith("goto") || line.startsWith("return") ||
                line.startsWith("ireturn") || line.startsWith("areturn") ||
                line.startsWith("if");
    }
}