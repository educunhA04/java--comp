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

        // Calculate maximum stack size needed
        int limitStack = calculateStackSize(method);
        code.append(TAB).append(".limit stack ").append(limitStack).append(NL);

        // Calculate maximum local variable slots needed
        int limitLocals = calculateLocalsLimit(method);
        code.append(TAB).append(".limit locals ").append(limitLocals).append(NL);

        return code.toString();
    }

    // Calculate accurate locals limit
    private int calculateLocalsLimit(Method method) {
        int maxLocal = 0;

        // Non-static methods need slot 0 for 'this'
        if (!method.isStaticMethod()) {
            maxLocal = 1;
        }

        // Count parameter slots
        for (var param : method.getParams()) {
            maxLocal++;
            // Note: long and double would take 2 slots, but not relevant for this project
        }

        // Check all variable table entries
        for (var entry : method.getVarTable().values()) {
            int reg = entry.getVirtualReg();
            maxLocal = Math.max(maxLocal, reg + 1);
        }

        return Math.max(maxLocal, 1); // At least 1
    }

    // Improved stack size calculation
    private int calculateStackSize(Method method) {
        int maxStack = 1; // Minimum stack size
        int currentStack = 0;

        // Generate all instruction code first to analyze
        StringBuilder allCode = new StringBuilder();
        for (var inst : method.getInstructions()) {
            allCode.append(mainGenerator.apply(inst));
        }

        String[] lines = allCode.toString().split("\\n");

        for (String line : lines) {
            line = line.trim();
            if (line.isEmpty() || line.endsWith(":")) {
                continue; // Skip empty lines and labels
            }

            int stackChange = calculateStackChange(line);
            currentStack += stackChange;
            currentStack = Math.max(0, currentStack); // Stack can't go negative
            maxStack = Math.max(maxStack, currentStack);

            // Reset stack after certain instructions
            if (isStackResettingInstruction(line)) {
                currentStack = hasReturnValue(line) ? 1 : 0;
            }
        }

        // Ensure reasonable bounds (minimum 2 for safety, maximum 10 for sanity)
        return Math.min(Math.max(maxStack, 2), 10);
    }

    // Calculate stack depth change for a single instruction
    private int calculateStackChange(String instruction) {
        String inst = instruction.trim();

        // Constants and loads - push 1 value
        if (inst.startsWith("iconst") || inst.startsWith("bipush") ||
                inst.startsWith("sipush") || inst.startsWith("ldc") ||
                inst.startsWith("iload") || inst.startsWith("aload")) {
            return 1;
        }

        // Stores - pop 1 value
        if (inst.startsWith("istore") || inst.startsWith("astore")) {
            return -1;
        }

        // Binary arithmetic operations - pop 2, push 1
        if (inst.matches("i(add|sub|mul|div)")) {
            return -1;
        }

        // Array operations
        if (inst.equals("arraylength")) {
            return 0; // pop array, push length
        }
        if (inst.equals("iaload") || inst.equals("aaload")) {
            return -1; // pop array + index, push element
        }
        if (inst.equals("iastore") || inst.equals("aastore")) {
            return -3; // pop array + index + value
        }
        if (inst.startsWith("newarray") || inst.startsWith("anewarray")) {
            return 0; // pop size, push array
        }

        // Conditional branches
        if (inst.startsWith("if_icmp")) {
            return -2; // pop two values for comparison
        }
        if (inst.matches("if(eq|ne|lt|le|gt|ge)")) {
            return -1; // pop one value for comparison
        }

        // Return instructions
        if (inst.equals("return")) {
            return 0;
        }
        if (inst.equals("ireturn") || inst.equals("areturn")) {
            return -1; // pop return value
        }

        // Method calls - need more sophisticated analysis
        if (inst.startsWith("invoke")) {
            return calculateMethodCallStackChange(inst);
        }

        // Field operations
        if (inst.startsWith("getfield")) {
            return 0; // pop object, push field value
        }
        if (inst.startsWith("putfield")) {
            return -2; // pop object and value
        }

        // Object creation
        if (inst.startsWith("new ")) { // Space to avoid "newarray"
            return 1; // push new object reference
        }

        // Other common instructions
        if (inst.equals("dup")) {
            return 1; // duplicate top stack value
        }
        if (inst.equals("pop")) {
            return -1; // remove top stack value
        }
        if (inst.startsWith("goto")) {
            return 0; // no stack change
        }

        return 0; // Default for unknown instructions
    }

    // Calculate stack change for method calls
    private int calculateMethodCallStackChange(String instruction) {
        try {
            int parenStart = instruction.indexOf('(');
            int parenEnd = instruction.indexOf(')', parenStart);

            if (parenStart == -1 || parenEnd == -1) {
                return -1; // Conservative estimate
            }

            String signature = instruction.substring(parenStart + 1, parenEnd);
            int paramCount = countParameters(signature);

            // Non-static methods also consume 'this' reference
            if (instruction.startsWith("invokevirtual") || instruction.startsWith("invokespecial")) {
                paramCount++;
            }

            // Check if method returns a value
            String returnPart = instruction.substring(parenEnd + 1).trim();
            boolean hasReturn = !returnPart.equals("V") && !returnPart.equals(".V") && !returnPart.isEmpty();

            return hasReturn ? -paramCount + 1 : -paramCount;
        } catch (Exception e) {
            return -1; // Conservative fallback
        }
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

    // Check if instruction resets the stack state
    private boolean isStackResettingInstruction(String instruction) {
        return instruction.startsWith("invoke") ||
                instruction.startsWith("return") ||
                instruction.equals("pop") ||
                instruction.startsWith("putfield");
    }

    // Check if instruction produces a return value
    private boolean hasReturnValue(String instruction) {
        if (!instruction.startsWith("invoke")) return false;

        int parenEnd = instruction.lastIndexOf(')');
        if (parenEnd == -1) return false;

        String returnType = instruction.substring(parenEnd + 1).trim();
        return !returnType.equals("V") && !returnType.equals(".V") && !returnType.isEmpty();
    }
}