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

        // Split by method boundaries more carefully
        String[] lines = ollirCode.split("\\n");
        StringBuilder currentMethod = new StringBuilder();
        boolean inMethod = false;
        int braceCount = 0;

        for (String line : lines) {
            if (line.trim().startsWith(".method")) {
                // Start of a new method
                if (inMethod && currentMethod.length() > 0) {
                    // Process the previous method
                    String optimizedMethod = allocateRegistersInMethod(currentMethod.toString());
                    result.append(optimizedMethod);
                    currentMethod = new StringBuilder();
                }
                inMethod = true;
                braceCount = 0;
                currentMethod.append(line).append("\n");
            } else if (inMethod) {
                currentMethod.append(line).append("\n");

                // Count braces to detect method end
                for (char c : line.toCharArray()) {
                    if (c == '{') braceCount++;
                    if (c == '}') braceCount--;
                }

                // If braces are balanced and we hit a closing brace, method is done
                if (braceCount == 0 && line.trim().equals("}")) {
                    String optimizedMethod = allocateRegistersInMethod(currentMethod.toString());
                    result.append(optimizedMethod);
                    currentMethod = new StringBuilder();
                    inMethod = false;
                }
            } else {
                // Not in a method, just append the line
                result.append(line).append("\n");
            }
        }

        // Handle any remaining method
        if (inMethod && currentMethod.length() > 0) {
            String optimizedMethod = allocateRegistersInMethod(currentMethod.toString());
            result.append(optimizedMethod);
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

        // Track definitions and uses more precisely
        Map<String, Integer> firstDef = new HashMap<>();
        Map<String, Integer> lastUse = new HashMap<>();

        // Initialize parameters as being "live" from the start
        for (String param : parameters) {
            firstDef.put(param, 0);
            lastUse.put(param, 0); // Will be updated if used
        }

        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (line.isEmpty() || line.startsWith(".") || line.startsWith("}") ||
                    line.contains("goto") || line.contains(":") || line.startsWith("ret") ||
                    line.startsWith("if(") || line.startsWith("invokespecial")) {
                continue;
            }

            // Find variable definitions (left side of assignments)
            Matcher assignMatcher = ASSIGNMENT_PATTERN.matcher(line);
            if (assignMatcher.find()) {
                String fullVar = assignMatcher.group(1); // e.g., "a.i32"
                String var = fullVar.split("\\.")[0]; // e.g., "a"
                if (isLocalVariable(var)) {
                    firstDef.putIfAbsent(var, i);
                    lastUse.put(var, i); // A variable is "used" when it's defined
                }
            }

            // Find variable uses by parsing the entire line
            // Look for patterns like "varName.type" in expressions
            Pattern varUsePattern = Pattern.compile("\\b([a-zA-Z_][a-zA-Z0-9_]*)\\.[a-zA-Z0-9_.]+");
            Matcher varUseMatcher = varUsePattern.matcher(line);
            while (varUseMatcher.find()) {
                String var = varUseMatcher.group(1);
                if (isLocalVariable(var) && !isBeingDefined(line, var)) {
                    lastUse.put(var, i);
                    firstDef.putIfAbsent(var, i);
                }
            }
        }

        // Build lifetime intervals - a variable is live from its first definition to its last use
        for (String var : firstDef.keySet()) {
            Set<Integer> lifetime = new HashSet<>();
            int start = firstDef.get(var);
            int end = lastUse.getOrDefault(var, start);

            // A variable is live from definition until after its last use
            for (int i = start; i <= end; i++) {
                lifetime.add(i);
            }

            lifetimes.put(var, lifetime);
        }

        return lifetimes;
    }

    /**
     * Check if a variable is being defined (assigned to) on this line.
     */
    private boolean isBeingDefined(String line, String var) {
        Pattern defPattern = Pattern.compile("^\\s*" + Pattern.quote(var) + "\\.[a-zA-Z0-9_.]+\\s*:=");
        return defPattern.matcher(line).find();
    }

    /**
     * Check if a variable is being defined on the same line (left side of assignment).
     */
    private boolean isDefinedOnSameLine(String line, String var) {
        Matcher assignMatcher = ASSIGNMENT_PATTERN.matcher(line);
        if (assignMatcher.find()) {
            String definedVar = assignMatcher.group(1).split("\\.")[0];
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

        // Two variables interfere if their lifetimes overlap AND they can't be coalesced
        List<String> variables = new ArrayList<>(lifetimes.keySet());
        for (int i = 0; i < variables.size(); i++) {
            for (int j = i + 1; j < variables.size(); j++) {
                String var1 = variables.get(i);
                String var2 = variables.get(j);

                Set<Integer> lifetime1 = lifetimes.get(var1);
                Set<Integer> lifetime2 = lifetimes.get(var2);

                // Check for overlap
                boolean hasOverlap = false;
                for (Integer line : lifetime1) {
                    if (lifetime2.contains(line)) {
                        hasOverlap = true;
                        break;
                    }
                }

                if (hasOverlap) {
                    // Check if variables can be coalesced (one dies as other is born)
                    boolean canCoalesce = canCoalesceVariables(var1, var2, lifetimes);

                    if (!canCoalesce) {
                        graph.get(var1).add(var2);
                        graph.get(var2).add(var1);
                    }
                }
            }
        }

        return graph;
    }

    /**
     * Check if two variables can be coalesced (share the same register).
     * This happens in cases like: a = 0; b = a; where a dies and b is born.
     */
    private boolean canCoalesceVariables(String var1, String var2, Map<String, Set<Integer>> lifetimes) {
        Set<Integer> lifetime1 = lifetimes.get(var1);
        Set<Integer> lifetime2 = lifetimes.get(var2);

        if (lifetime1.isEmpty() || lifetime2.isEmpty()) {
            return false;
        }

        // For simple sequential assignments like a=0; b=a; c=b; d=c;
        // Variables can often be coalesced if their lifetimes barely overlap

        Integer var1End = Collections.max(lifetime1);
        Integer var2Start = Collections.min(lifetime2);
        Integer var1Start = Collections.min(lifetime1);
        Integer var2End = Collections.max(lifetime2);

        // Check if var1 ends when var2 starts (sequential pattern)
        boolean sequential1 = var1End.equals(var2Start) || var1End + 1 == var2Start;

        // Check if var2 ends when var1 starts (reverse sequential)
        boolean sequential2 = var2End.equals(var1Start) || var2End + 1 == var1Start;

        // Check overlap - if they only overlap at one point and are sequential, they can coalesce
        Set<Integer> overlap = new HashSet<>(lifetime1);
        overlap.retainAll(lifetime2);

        boolean minimalOverlap = overlap.size() <= 1;

        return (sequential1 || sequential2) && minimalOverlap;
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
     * Performs graph coloring with parameter preference and minimum register usage.
     */
    private Map<String, Integer> performGraphColoring(Map<String, Set<String>> interferenceGraph,
                                                      Set<String> parameters) {
        Map<String, Integer> allocation = new HashMap<>();
        List<String> allVars = new ArrayList<>(interferenceGraph.keySet());

        // Sort variables by priority: parameters first, then by degree (most constrained first)
        allVars.sort((v1, v2) -> {
            boolean v1IsParam = parameters.contains(v1);
            boolean v2IsParam = parameters.contains(v2);

            if (v1IsParam && !v2IsParam) return -1;
            if (!v1IsParam && v2IsParam) return 1;

            // Both are params or both are locals - sort by interference degree
            int v1Degree = interferenceGraph.get(v1).size();
            int v2Degree = interferenceGraph.get(v2).size();
            return Integer.compare(v2Degree, v1Degree); // Higher degree first
        });

        // Assign registers
        for (String var : allVars) {
            Set<Integer> usedColors = new HashSet<>();

            // Check what colors/registers are used by interfering variables
            for (String neighbor : interferenceGraph.get(var)) {
                if (allocation.containsKey(neighbor)) {
                    usedColors.add(allocation.get(neighbor));
                }
            }

            // Find the lowest available color/register
            int color = 0;
            while (usedColors.contains(color)) {
                color++;
            }

            allocation.put(var, color);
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
            // Don't replace "this" since it's handled specially in OLLIR
            for (Map.Entry<String, Integer> entry : allocation.entrySet()) {
                String oldVar = entry.getKey();
                if (oldVar.equals("this")) {
                    continue; // Skip "this" - it's not a local variable
                }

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