package pt.up.fe.comp2025.optimization;

import pt.up.fe.comp.jmm.ollir.OllirResult;
import pt.up.fe.comp2025.CompilerConfig;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * OLLIR-level optimizer that performs register allocation and other optimizations.
 */
public class OllirOptimizer {

    private static final Pattern TEMP_VAR_PATTERN = Pattern.compile("(t\\d+)\\.(\\w+)");
    private static final Pattern ASSIGN_PATTERN = Pattern.compile("^\\s*(\\w+\\.\\w+)\\s*:=\\.(\\w+)\\s+(.+);\\s*$");

    /**
     * Performs OLLIR-level optimizations including register allocation.
     */
    public OllirResult optimizeOllir(OllirResult ollirResult) {
        String ollirCode = ollirResult.getOllirCode();

        try {
            // Apply OLLIR-level optimizations
            String optimizedCode = ollirCode;

            // 1. Remove redundant temporary variable assignments
            optimizedCode = removeRedundantAssignments(optimizedCode);

            // 2. Optimize temporary variable usage (basic register allocation)
            optimizedCode = optimizeTemporaryVariables(optimizedCode);

            // 3. Remove dead code (unused assignments)
            optimizedCode = removeDeadCode(optimizedCode);

            // 4. Apply register allocation if configured
            optimizedCode = applyRegisterAllocation(optimizedCode, ollirResult);

            // Create new result with optimized code
            return new OllirResult(optimizedCode, ollirResult.getConfig());

        } catch (Exception e) {
            // If optimization fails, return original code
            System.err.println("OLLIR optimization failed: " + e.getMessage());
            e.printStackTrace();
            return ollirResult;
        }
    }

    /**
     * Applies register allocation based on compiler configuration.
     */
    private String applyRegisterAllocation(String ollirCode, OllirResult ollirResult) {
        // Get register allocation parameter from config
        int maxRegisters = getRegisterAllocationParameter(ollirResult);

        System.out.println("Register allocation mode: " + maxRegisters);

        if (maxRegisters != -1) {
            try {
                RegisterAllocator allocator = new RegisterAllocator(maxRegisters);
                String allocatedCode = allocator.allocateRegisters(ollirCode);

                // Print register allocation report if requested
                if (maxRegisters >= 0) {
                    allocator.printReport();
                }

                System.out.println("Register allocation applied successfully");
                return allocatedCode;
            } catch (RuntimeException e) {
                System.err.println("Register allocation failed: " + e.getMessage());
                e.printStackTrace();
                if (maxRegisters > 0) {
                    // If we have a strict register limit and it fails, we should abort
                    throw e;
                }
                // Otherwise, fall back to original code
                return ollirCode;
            }
        }

        System.out.println("Register allocation skipped (mode = -1)");
        return ollirCode;
    }

    /**
     * Gets the register allocation parameter from configuration.
     *
     * Register allocation modes:
     * - n >= 1: Use at most n local variables, abort if not possible
     * - n = 0: Use as few local variables as possible
     * - n = -1: Use original variables (no allocation)
     */
    private int getRegisterAllocationParameter(OllirResult ollirResult) {
        Map<String, String> config = ollirResult.getConfig();

        // Look for register allocation parameter
        if (config.containsKey("registerAllocation")) {
            try {
                return Integer.parseInt(config.get("registerAllocation"));
            } catch (NumberFormatException e) {
                System.err.println("Invalid register allocation parameter: " + config.get("registerAllocation"));
            }
        }

        // Check for the -r flag with different patterns
        if (config.containsKey("r")) {
            try {
                return Integer.parseInt(config.get("r"));
            } catch (NumberFormatException e) {
                System.err.println("Invalid register allocation parameter: " + config.get("r"));
            }
        }

        // Check for optimize flag - if optimizations are enabled, use register allocation
        if (config.containsKey("optimize") && Boolean.parseBoolean(config.get("optimize"))) {
            return 0; // Use minimum registers when optimization is enabled
        }

        // Always enable register allocation for now (testing purposes)
        // In production, this should be -1 by default
        return 0; // Use minimum registers
    }

    /**
     * Removes redundant assignments where a temporary variable is immediately
     * assigned to another variable without being used elsewhere.
     */
    private String removeRedundantAssignments(String ollirCode) {
        String[] lines = ollirCode.split("\\n");
        List<String> optimizedLines = new ArrayList<>();

        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();

            // Look for pattern: tmp = expr; var = tmp;
            if (i < lines.length - 1) {
                String nextLine = lines[i + 1].trim();

                Matcher currentMatcher = ASSIGN_PATTERN.matcher(line);
                Matcher nextMatcher = ASSIGN_PATTERN.matcher(nextLine);

                if (currentMatcher.matches() && nextMatcher.matches()) {
                    String currentVar = currentMatcher.group(1);
                    String nextRHS = nextMatcher.group(3);

                    // If next line just assigns current temp var, merge them
                    if (nextRHS.equals(currentVar) && currentVar.startsWith("t")) {
                        // Check if temp var is used elsewhere
                        if (!isVariableUsedElsewhere(lines, currentVar, i, i + 1)) {
                            // Replace with direct assignment
                            String directAssign = nextMatcher.group(1) + " :=." +
                                    nextMatcher.group(2) + " " + currentMatcher.group(3) + ";";
                            optimizedLines.add(getIndentation(lines[i]) + directAssign);
                            i++; // Skip next line
                            continue;
                        }
                    }
                }
            }

            optimizedLines.add(lines[i]);
        }

        return String.join("\n", optimizedLines);
    }

    /**
     * Optimizes temporary variable usage by reusing registers when possible.
     */
    private String optimizeTemporaryVariables(String ollirCode) {
        // Split into methods and optimize each separately
        StringBuilder result = new StringBuilder();
        String[] parts = ollirCode.split("(?=\\.method)");

        for (String part : parts) {
            if (part.trim().isEmpty()) {
                continue;
            }

            if (part.contains(".method")) {
                result.append(optimizeMethodTemporaries(part));
            } else {
                result.append(part);
            }
        }

        return result.toString();
    }

    /**
     * Optimizes temporary variables within a single method.
     */
    private String optimizeMethodTemporaries(String methodCode) {
        String[] lines = methodCode.split("\\n");
        Map<String, String> tempVarMapping = new HashMap<>();
        Set<String> usedTempVars = new HashSet<>();
        int nextTempId = 0;

        // First pass: identify all temporary variables and their types
        Map<String, String> tempTypes = new HashMap<>();
        for (String line : lines) {
            Matcher matcher = TEMP_VAR_PATTERN.matcher(line);
            while (matcher.find()) {
                String tempVar = matcher.group(1);
                String type = matcher.group(2);
                tempTypes.put(tempVar, type);
            }
        }

        // Second pass: assign new temporary variable names, reusing when possible
        List<String> optimizedLines = new ArrayList<>();

        for (String line : lines) {
            String optimizedLine = line;

            // Replace temporary variables with optimized ones
            Matcher matcher = TEMP_VAR_PATTERN.matcher(line);
            StringBuffer sb = new StringBuffer();

            while (matcher.find()) {
                String originalTemp = matcher.group(1);
                String type = matcher.group(2);

                String mappedTemp = tempVarMapping.get(originalTemp);
                if (mappedTemp == null) {
                    // Find a reusable temp var of the same type or create new one
                    mappedTemp = findReusableTempVar(usedTempVars, type, nextTempId);
                    if (mappedTemp == null) {
                        mappedTemp = "t" + nextTempId++;
                    }
                    tempVarMapping.put(originalTemp, mappedTemp);
                }

                usedTempVars.add(mappedTemp);
                matcher.appendReplacement(sb, mappedTemp + "." + type);
            }
            matcher.appendTail(sb);
            optimizedLine = sb.toString();

            optimizedLines.add(optimizedLine);
        }

        return String.join("\n", optimizedLines);
    }

    /**
     * Finds a reusable temporary variable of the same type.
     */
    private String findReusableTempVar(Set<String> usedVars, String type, int maxId) {
        // Simple heuristic: reuse temp vars that aren't currently in use
        for (int i = 0; i < maxId; i++) {
            String candidate = "t" + i;
            if (!usedVars.contains(candidate)) {
                return candidate;
            }
        }
        return null;
    }

    /**
     * Removes dead code (assignments to variables that are never used).
     */
    private String removeDeadCode(String ollirCode) {
        String[] lines = ollirCode.split("\\n");
        List<String> optimizedLines = new ArrayList<>();

        // Simple dead code elimination for temporary variables
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();

            Matcher matcher = ASSIGN_PATTERN.matcher(line);
            if (matcher.matches()) {
                String assignedVar = matcher.group(1);

                // If it's a temporary variable, check if it's used later
                if (assignedVar.startsWith("t") &&
                        !isVariableUsedAfter(lines, assignedVar.split("\\.")[0], i)) {
                    // Skip this dead assignment
                    continue;
                }
            }

            optimizedLines.add(lines[i]);
        }

        return String.join("\n", optimizedLines);
    }

    /**
     * Checks if a variable is used elsewhere in the code.
     */
    private boolean isVariableUsedElsewhere(String[] lines, String varName, int... skipLines) {
        Set<Integer> skipSet = new HashSet<>();
        for (int skip : skipLines) {
            skipSet.add(skip);
        }

        String baseVarName = varName.split("\\.")[0];

        for (int i = 0; i < lines.length; i++) {
            if (skipSet.contains(i)) continue;

            String line = lines[i];
            if (line.contains(baseVarName) && !line.trim().startsWith(baseVarName + ".")) {
                return true;
            }
        }
        return false;
    }

    /**
     * Checks if a variable is used after a given line.
     */
    private boolean isVariableUsedAfter(String[] lines, String varName, int afterLine) {
        for (int i = afterLine + 1; i < lines.length; i++) {
            if (lines[i].contains(varName)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Gets the indentation of a line.
     */
    private String getIndentation(String line) {
        int i = 0;
        while (i < line.length() && Character.isWhitespace(line.charAt(i))) {
            i++;
        }
        return line.substring(0, i);
    }
}