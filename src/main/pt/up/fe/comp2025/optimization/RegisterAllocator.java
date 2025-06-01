package pt.up.fe.comp2025.optimization;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Register allocator for OLLIR code that implements the -r=<n> option requirements.
 *
 * - n ≥ 1: Use at most <n> local variables, report mapping, abort if not enough
 * - n = 0: Use as few local variables as possible, report mapping
 * - n = -1: Use as many variables as originally present (default)
 */
public class RegisterAllocator {

    private static final Pattern VAR_PATTERN = Pattern.compile("\\b([a-zA-Z_][a-zA-Z0-9_]*)(\\.[a-zA-Z0-9_.]+)?\\b");
    private static final Pattern ASSIGNMENT_PATTERN = Pattern.compile("^\\s*([a-zA-Z_][a-zA-Z0-9_]*)(\\.[a-zA-Z0-9_.]+)?\\s*:=");
    private static final Pattern METHOD_SIGNATURE_PATTERN = Pattern.compile("\\.method\\s+(?:public\\s+)?(?:static\\s+)?(?:varargs\\s+)?(\\w+)\\s*\\(([^)]*)\\)");

    private final int maxRegisters;
    private final Map<String, Integer> variableMapping = new HashMap<>();
    private final Map<String, String> registerReport = new HashMap<>();

    public RegisterAllocator(int maxRegisters) {
        this.maxRegisters = maxRegisters;
    }

    /**
     * Performs register allocation on OLLIR code.
     */
    public String allocateRegisters(String ollirCode) {
        if (maxRegisters == -1) {
            // Default mode: use original variables
            return ollirCode;
        }

        StringBuilder result = new StringBuilder();
        String[] parts = ollirCode.split("(?=\\.method)");

        for (String part : parts) {
            if (part.trim().isEmpty()) {
                continue;
            }

            if (part.contains(".method")) {
                String optimizedMethod = allocateRegistersInMethod(part);
                result.append(optimizedMethod);
            } else {
                result.append(part);
            }
        }

        return result.toString();
    }

    /**
     * Allocates registers within a single method.
     */
    private String allocateRegistersInMethod(String methodCode) {
        String methodName = extractMethodName(methodCode);

        // Reset for new method
        variableMapping.clear();

        // Extract method parameters first
        Set<String> parameters = extractParameters(methodCode);

        // Analyze variable usage and lifetimes
        Map<String, Set<Integer>> variableLifetimes = analyzeVariableLifetimes(methodCode, parameters);

        // Build interference graph
        Map<String, Set<String>> interferenceGraph = buildInterferenceGraph(variableLifetimes);

        // Perform register allocation
        Map<String, Integer> allocation = performGraphColoring(interferenceGraph, parameters);

        // Check if allocation fits within register limit
        if (maxRegisters > 0) {
            int maxUsedRegister = allocation.values().stream().mapToInt(Integer::intValue).max().orElse(-1);
            if (maxUsedRegister >= maxRegisters) {
                throw new RuntimeException(
                        String.format("Method %s requires %d registers but only %d available",
                                methodName, maxUsedRegister + 1, maxRegisters));
            }
        }

        // Apply allocation to method code
        String allocatedCode = applyAllocation(methodCode, allocation);

        // Generate report
        generateReport(methodName, allocation);

        return allocatedCode;
    }

    /**
     * Extracts method name from method code.
     */
    private String extractMethodName(String methodCode) {
        Matcher matcher = METHOD_SIGNATURE_PATTERN.matcher(methodCode);
        return matcher.find() ? matcher.group(1) : "unknown";
    }

    /**
     * Extracts parameter names from method signature.
     */
    private Set<String> extractParameters(String methodCode) {
        Set<String> params = new HashSet<>();
        Matcher matcher = METHOD_SIGNATURE_PATTERN.matcher(methodCode);

        if (matcher.find()) {
            String paramString = matcher.group(2);
            if (paramString != null && !paramString.trim().isEmpty()) {
                // Parse parameters like "arg.i32, param2.bool"
                String[] paramParts = paramString.split(",");
                for (String part : paramParts) {
                    String trimmed = part.trim();
                    if (!trimmed.isEmpty()) {
                        String paramName = trimmed.split("\\.")[0];
                        params.add(paramName);
                    }
                }
            }
        }

        return params;
    }

    /**
     * Analyzes variable lifetimes with improved liveness analysis.
     */
    private Map<String, Set<Integer>> analyzeVariableLifetimes(String methodCode, Set<String> parameters) {
        String[] lines = methodCode.split("\\n");
        Map<String, Set<Integer>> lifetimes = new HashMap<>();

        // Track definitions and uses
        Map<String, Integer> firstDef = new HashMap<>();
        Map<String, Integer> lastUse = new HashMap<>();
        Map<String, Set<Integer>> allUses = new HashMap<>();

        // Initialize parameters as being "defined" at the start
        for (String param : parameters) {
            firstDef.put(param, 0);
            allUses.put(param, new HashSet<>());
        }

        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();

            // Find variable definitions (left side of assignments)
            Matcher assignMatcher = ASSIGNMENT_PATTERN.matcher(line);
            if (assignMatcher.find()) {
                String var = assignMatcher.group(1);
                if (isLocalVariable(var)) {
                    firstDef.putIfAbsent(var, i);
                    allUses.putIfAbsent(var, new HashSet<>());
                }
            }

            // Find variable uses (right side of assignments and in expressions)
            Matcher varMatcher = VAR_PATTERN.matcher(line);
            while (varMatcher.find()) {
                String var = varMatcher.group(1);
                if (isLocalVariable(var) && !isDefinedOnSameLine(line, var)) {
                    lastUse.put(var, i);
                    allUses.computeIfAbsent(var, k -> new HashSet<>()).add(i);
                }
            }
        }

        // Build more accurate lifetime intervals
        for (String var : firstDef.keySet()) {
            Set<Integer> lifetime = new HashSet<>();
            int start = firstDef.get(var);
            int end = lastUse.getOrDefault(var, start);

            // For more precise analysis: a variable is live from its definition
            // until just before its last use (inclusive)
            for (int i = start; i <= end; i++) {
                lifetime.add(i);
            }

            // Special case: if variable is defined and used on same line,
            // it's only live on that line
            if (start == end && allUses.get(var).size() == 1) {
                lifetime.clear();
                lifetime.add(start);
            }

            lifetimes.put(var, lifetime);
        }

        return lifetimes;
    }

    /**
     * Check if a variable is being defined on the same line (left side of assignment).
     */
    private boolean isDefinedOnSameLine(String line, String var) {
        Matcher assignMatcher = ASSIGNMENT_PATTERN.matcher(line);
        if (assignMatcher.find()) {
            String definedVar = assignMatcher.group(1);
            return var.equals(definedVar);
        }
        return false;
    }

    /**
     * Builds interference graph with improved logic.
     */
    private Map<String, Set<String>> buildInterferenceGraph(Map<String, Set<Integer>> lifetimes) {
        Map<String, Set<String>> graph = new HashMap<>();

        for (String var : lifetimes.keySet()) {
            graph.put(var, new HashSet<>());
        }

        // Two variables interfere if their lifetimes overlap
        for (String var1 : lifetimes.keySet()) {
            for (String var2 : lifetimes.keySet()) {
                if (!var1.equals(var2)) {
                    Set<Integer> lifetime1 = lifetimes.get(var1);
                    Set<Integer> lifetime2 = lifetimes.get(var2);

                    // Check for overlap, but be more precise about interference
                    boolean interfere = false;
                    for (Integer line : lifetime1) {
                        if (lifetime2.contains(line)) {
                            // Additional check: variables don't interfere if one dies
                            // as the other is born on the same line
                            if (!isSequentialDefUse(line, var1, var2, lifetimes)) {
                                interfere = true;
                                break;
                            }
                        }
                    }

                    if (interfere) {
                        graph.get(var1).add(var2);
                        graph.get(var2).add(var1);
                    }
                }
            }
        }

        return graph;
    }

    /**
     * Check if two variables have sequential def-use pattern (one dies as other is born).
     */
    private boolean isSequentialDefUse(Integer line, String var1, String var2,
                                       Map<String, Set<Integer>> lifetimes) {
        Set<Integer> lifetime1 = lifetimes.get(var1);
        Set<Integer> lifetime2 = lifetimes.get(var2);

        // If var1 ends exactly where var2 begins, they might not interfere
        boolean var1EndsHere = Collections.max(lifetime1).equals(line);
        boolean var2StartsHere = Collections.min(lifetime2).equals(line);

        return var1EndsHere && var2StartsHere;
    }

    /**
     * Performs graph coloring with parameter preference.
     */
    private Map<String, Integer> performGraphColoring(Map<String, Set<String>> interferenceGraph,
                                                      Set<String> parameters) {
        Map<String, Integer> allocation = new HashMap<>();
        Set<String> uncolored = new HashSet<>(interferenceGraph.keySet());

        // Allocate parameters first to maintain calling convention
        int nextRegister = 0;
        for (String param : parameters) {
            if (uncolored.contains(param)) {
                allocation.put(param, nextRegister++);
                uncolored.remove(param);
            }
        }

        // Simple greedy coloring algorithm for remaining variables
        while (!uncolored.isEmpty()) {
            // Find variable with minimum degree (fewest interferences)
            String minVar = null;
            int minDegree = Integer.MAX_VALUE;

            for (String var : uncolored) {
                long degree = interferenceGraph.get(var).stream().filter(uncolored::contains).count();
                if (degree < minDegree) {
                    minDegree = (int) degree;
                    minVar = var;
                }
            }

            // Assign lowest available color/register
            Set<Integer> usedColors = new HashSet<>();
            for (String neighbor : interferenceGraph.get(minVar)) {
                if (allocation.containsKey(neighbor)) {
                    usedColors.add(allocation.get(neighbor));
                }
            }

            int color = 0;
            while (usedColors.contains(color)) {
                color++;
            }

            allocation.put(minVar, color);
            uncolored.remove(minVar);
        }

        return allocation;
    }

    /**
     * Applies the register allocation to the method code.
     */
    private String applyAllocation(String methodCode, Map<String, Integer> allocation) {
        String[] lines = methodCode.split("\\n");
        StringBuilder result = new StringBuilder();

        for (String line : lines) {
            String modifiedLine = line;

            // Replace variable names with register names, but preserve type suffixes
            for (Map.Entry<String, Integer> entry : allocation.entrySet()) {
                String oldVar = entry.getKey();
                String newVar = "r" + entry.getValue();

                // Use word boundaries to avoid partial replacements
                // Keep type information intact
                String pattern = "\\b" + Pattern.quote(oldVar) + "(?=\\.)";
                modifiedLine = modifiedLine.replaceAll(pattern, newVar);

                // Also replace standalone variable references
                String standalonePattern = "\\b" + Pattern.quote(oldVar) + "\\b(?!\\.)";
                modifiedLine = modifiedLine.replaceAll(standalonePattern, newVar);
            }

            result.append(modifiedLine).append("\n");
        }

        return result.toString();
    }

    /**
     * Generates a report of the variable to register mapping.
     */
    private void generateReport(String methodName, Map<String, Integer> allocation) {
        StringBuilder report = new StringBuilder();
        report.append("Register allocation for method ").append(methodName).append(":\n");

        List<Map.Entry<String, Integer>> sortedEntries = new ArrayList<>(allocation.entrySet());
        sortedEntries.sort(Map.Entry.comparingByValue());

        for (Map.Entry<String, Integer> entry : sortedEntries) {
            report.append("  ").append(entry.getKey())
                    .append(" -> r").append(entry.getValue()).append("\n");
        }

        registerReport.put(methodName, report.toString());
    }

    /**
     * Improved check for local variables.
     */
    private boolean isLocalVariable(String varName) {
        // Exclude field accesses, literals, and keywords
        return !varName.contains(".") &&
                !varName.equals("this") &&
                !varName.matches("\\d+") && // not a literal number
                !varName.matches("true|false") && // not boolean literal
                varName.matches("[a-zA-Z_][a-zA-Z0-9_]*"); // valid identifier
    }

    /**
     * Returns the register allocation report for all methods.
     */
    public Map<String, String> getReport() {
        return new HashMap<>(registerReport);
    }

    /**
     * Prints the register allocation report.
     */
    public void printReport() {
        for (String report : registerReport.values()) {
            System.out.println(report);
        }
    }
}
