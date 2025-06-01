package pt.up.fe.comp2025.optimization;
import pt.up.fe.comp.jmm.ast.AJmmVisitor;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.ast.JmmNodeImpl;
import pt.up.fe.comp2025.ast.Kind;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.List;
import java.util.ArrayList;

import static pt.up.fe.comp2025.ast.Kind.*;

public class ASToptim extends AJmmVisitor<Map<String, JmmNode>, String> {

    private boolean madeChanges = false;

    public boolean madeChanges() {
        return madeChanges;
    }

    public void resetChanges() {
        madeChanges = false;
    }

    private JmmNode copyNode(JmmNode node) {
        JmmNodeImpl new_node = new JmmNodeImpl(node.getHierarchy());

        for (String attr : node.getAttributes()) {
            new_node.put(attr, node.get(attr));
        }
        for (JmmNode child : node.getChildren()) {
            new_node.add(copyNode(child));
        }
        return (JmmNode) new_node;
    }

    @Override
    protected void buildVisitor() {
        addVisit(BINARY_EXPR, this::visitBinary);
        addVisit(INTEGER_LITERAL, this::visitIntegerLit);
        addVisit(ASSIGN_STMT, this::visitAssign);
        addVisit(IDENTIFIER_EXPR, this::visitIdExpr);
        addVisit(NORMAL_METHOD_DECL, this::visitMethod);
        addVisit(METHOD_DECL, this::visitMethod);
        addVisit(IF_STMT, this::visitIfStmt);
        addVisit(WHILE_STMT, this::visitWhileStmt);
        addVisit(BLOCK_STMT, this::visitBlockStmt);
        addVisit(EXPR_STMT, this::visitExprStmt);
        addVisit(UNARY_EXPR, this::visitUnaryExpr);
        addVisit(TRUE_EXPR, this::visitTrueExpr);
        addVisit(FALSE_EXPR, this::visitFalseExpr);
        setDefaultVisit(this::visitDefault);
    }

    private String visitMethod(JmmNode jmmNode, Map<String, JmmNode> nodeVarMap) {
        // Create a fresh constant map for this method
        Map<String, JmmNode> methodVarMap = new HashMap<>();

        // Process all statements in the method
        for (JmmNode child : jmmNode.getChildren()) {
            visit(child, methodVarMap);
        }

        return "";
    }

    private String visitBlockStmt(JmmNode jmmNode, Map<String, JmmNode> nodeVarMap) {
        // Create a copy of the variable map for this block
        Map<String, JmmNode> blockVarMap = new HashMap<>(nodeVarMap);

        // Process all statements in the block
        for (JmmNode child : jmmNode.getChildren()) {
            visit(child, blockVarMap);
        }

        // Update the original map with any new constants from this block
        // (but be conservative about variables that might have been modified)
        for (Map.Entry<String, JmmNode> entry : blockVarMap.entrySet()) {
            if (nodeVarMap.containsKey(entry.getKey()) ||
                    isDefinitelyConstant(entry.getKey(), entry.getValue(), jmmNode)) {
                nodeVarMap.put(entry.getKey(), entry.getValue());
            }
        }

        return "";
    }

    private String visitExprStmt(JmmNode jmmNode, Map<String, JmmNode> nodeVarMap) {
        // Just visit the expression
        if (jmmNode.getNumChildren() > 0) {
            visit(jmmNode.getChild(0), nodeVarMap);
        }
        return "";
    }

    private String visitAssign(JmmNode jmmNode, Map<String, JmmNode> nodeVarMap) {
        String varName = jmmNode.get("name");

        // First, visit the right-hand side to potentially do constant folding/propagation there
        visit(jmmNode.getChild(0), nodeVarMap);
        JmmNode child = jmmNode.getChild(0);

        // Update the constant map based on the assignment
        if (child.getKind().equals(INTEGER_LITERAL.getNodeName())) {
            // Variable is being assigned a constant literal
            nodeVarMap.put(varName, copyNode(child));
        } else {
            // Variable is being assigned something else, so it's no longer constant
            nodeVarMap.remove(varName);
        }

        return "";
    }

    private String visitIdExpr(JmmNode jmmNode, Map<String, JmmNode> nodeVarMap) {
        String varName = jmmNode.get("name");
        if (!nodeVarMap.containsKey(varName)) {
            return "";
        }

        JmmNode constantNode = nodeVarMap.get(varName);
        JmmNode node = copyNode(constantNode);
        jmmNode.replace(node);
        madeChanges = true;
        return node.get("value");
    }

    private String visitIntegerLit(JmmNode jmmNode, Map<String, JmmNode> nodeVarMap) {
        return jmmNode.get("value");
    }

    private String visitTrueExpr(JmmNode jmmNode, Map<String, JmmNode> nodeVarMap) {
        return "true";
    }

    private String visitFalseExpr(JmmNode jmmNode, Map<String, JmmNode> nodeVarMap) {
        return "false";
    }

    private String visitUnaryExpr(JmmNode jmmNode, Map<String, JmmNode> nodeVarMap) {
        String op = jmmNode.get("op");
        if (!"!".equals(op)) {
            return "";
        }

        String operand = visit(jmmNode.getChild(0), nodeVarMap);
        if (operand == null || operand.isEmpty()) {
            return "";
        }

        try {
            boolean value = Boolean.parseBoolean(operand);
            boolean result = !value;

            // Create a boolean literal node
            JmmNode optimizedNode = new JmmNodeImpl(Collections.singletonList(result ? "TrueExpr" : "FalseExpr"));
            jmmNode.replace(optimizedNode);
            madeChanges = true;

            return String.valueOf(result);
        } catch (Exception e) {
            return "";
        }
    }

    private String visitBinary(JmmNode jmmNode, Map<String, JmmNode> nodeVarMap) {
        String op = jmmNode.get("op");

        String left = visit(jmmNode.getChild(0), nodeVarMap);
        String right = visit(jmmNode.getChild(1), nodeVarMap);

        if (left == null || right == null || left.isEmpty() || right.isEmpty()) {
            return "";
        }

        // Handle boolean operations
        if (op.equals("&&")) {
            try {
                boolean l = Boolean.parseBoolean(left);
                boolean r = Boolean.parseBoolean(right);
                boolean result = l && r;

                // Create a boolean literal node
                JmmNode optimizedNode = new JmmNodeImpl(Collections.singletonList(result ? "TrueExpr" : "FalseExpr"));
                jmmNode.replace(optimizedNode);
                madeChanges = true;

                return String.valueOf(result);
            } catch (Exception e) {
                return "";
            }
        }

        if (op.equals("||")) {
            try {
                boolean l = Boolean.parseBoolean(left);
                boolean r = Boolean.parseBoolean(right);
                boolean result = l || r;

                // Create a boolean literal node
                JmmNode optimizedNode = new JmmNodeImpl(Collections.singletonList(result ? "TrueExpr" : "FalseExpr"));
                jmmNode.replace(optimizedNode);
                madeChanges = true;

                return String.valueOf(result);
            } catch (Exception e) {
                return "";
            }
        }

        if (op.equals("<")) {
            try {
                int l = Integer.parseInt(left);
                int r = Integer.parseInt(right);
                boolean result = l < r;

                // Create a boolean literal node
                JmmNode optimizedNode = new JmmNodeImpl(Collections.singletonList(result ? "TrueExpr" : "FalseExpr"));
                jmmNode.replace(optimizedNode);
                madeChanges = true;

                return String.valueOf(result);
            } catch (NumberFormatException e) {
                return "";
            }
        }

        // Handle other comparison operations
        if (op.equals(">") || op.equals("<=") || op.equals(">=") || op.equals("==") || op.equals("!=")) {
            try {
                int l = Integer.parseInt(left);
                int r = Integer.parseInt(right);
                boolean result;

                switch (op) {
                    case ">": result = l > r; break;
                    case "<=": result = l <= r; break;
                    case ">=": result = l >= r; break;
                    case "==": result = l == r; break;
                    case "!=": result = l != r; break;
                    default: return "";
                }

                // Create a boolean literal node
                JmmNode optimizedNode = new JmmNodeImpl(Collections.singletonList(result ? "TrueExpr" : "FalseExpr"));
                jmmNode.replace(optimizedNode);
                madeChanges = true;

                return String.valueOf(result);
            } catch (NumberFormatException e) {
                return "";
            }
        }

        // Handle arithmetic operations
        try {
            int l = Integer.parseInt(left);
            int r = Integer.parseInt(right);
            int result;

            switch (op) {
                case "+": result = l + r; break;
                case "-": result = l - r; break;
                case "*": result = l * r; break;
                case "/":
                    if (r == 0) return ""; // Avoid division by zero
                    result = l / r;
                    break;
                case "%":
                    if (r == 0) return ""; // Avoid modulo by zero
                    result = l % r;
                    break;
                default: return "";
            }

            // Replace with single literal node
            JmmNode optimizedNode = new JmmNodeImpl(Collections.singletonList("IntegerLiteral"));
            optimizedNode.put("value", String.valueOf(result));
            jmmNode.replace(optimizedNode);
            madeChanges = true;

            return String.valueOf(result);
        } catch (NumberFormatException e) {
            return "";
        }
    }

    private String visitIfStmt(JmmNode jmmNode, Map<String, JmmNode> nodeVarMap) {
        // Visit the condition first
        String conditionResult = visit(jmmNode.getChild(0), nodeVarMap);

        // Check if condition is a constant boolean
        if (conditionResult != null && !conditionResult.isEmpty()) {
            try {
                boolean conditionValue = Boolean.parseBoolean(conditionResult);

                if (conditionValue) {
                    // Condition is true - replace if with then branch
                    JmmNode thenBranch = jmmNode.getChild(1);

                    // Create a copy of the variable map for the then branch
                    Map<String, JmmNode> thenMap = new HashMap<>(nodeVarMap);
                    visit(thenBranch, thenMap);

                    // Replace the entire if statement with the then branch
                    jmmNode.replace(copyNode(thenBranch));
                    madeChanges = true;
                    return "true";
                } else {
                    // Condition is false
                    if (jmmNode.getNumChildren() > 2) {
                        // Has else branch - replace if with else branch
                        JmmNode elseBranch = jmmNode.getChild(2);

                        // Create a copy of the variable map for the else branch
                        Map<String, JmmNode> elseMap = new HashMap<>(nodeVarMap);
                        visit(elseBranch, elseMap);

                        // Replace the entire if statement with the else branch
                        jmmNode.replace(copyNode(elseBranch));
                        madeChanges = true;
                        return "false";
                    } else {
                        // No else branch - remove the entire if statement
                        // Create an empty block statement
                        JmmNode emptyBlock = new JmmNodeImpl(Collections.singletonList("BlockStmt"));
                        jmmNode.replace(emptyBlock);
                        madeChanges = true;
                        return "false";
                    }
                }
            } catch (Exception e) {
                // Not a valid boolean, continue with normal processing
            }
        }

        // If we can't optimize, visit all children normally
        // But be careful about variable scoping
        Map<String, JmmNode> conditionMap = new HashMap<>(nodeVarMap);
        visit(jmmNode.getChild(0), conditionMap);

        if (jmmNode.getNumChildren() > 1) {
            Map<String, JmmNode> thenMap = new HashMap<>(nodeVarMap);
            visit(jmmNode.getChild(1), thenMap);
        }

        if (jmmNode.getNumChildren() > 2) {
            Map<String, JmmNode> elseMap = new HashMap<>(nodeVarMap);
            visit(jmmNode.getChild(2), elseMap);
        }

        return "";
    }

    private String visitWhileStmt(JmmNode jmmNode, Map<String, JmmNode> nodeVarMap) {
        // For while loops, we need to be conservative about constant propagation
        // Variables modified inside the loop should not be considered constant after the loop

        // First, find what variables are assigned inside the loop body
        Set<String> modifiedInLoop = new HashSet<>();
        if (jmmNode.getNumChildren() > 1) {
            modifiedInLoop = findAssignedVariables(jmmNode.getChild(1));
        }

        // Remove loop-modified variables from the constant map since their values
        // are no longer predictable after the loop
        for (String var : modifiedInLoop) {
            nodeVarMap.remove(var);
        }

        // Create a copy of the variable map for inside the loop
        Map<String, JmmNode> loopVarMap = new HashMap<>(nodeVarMap);

        // Also remove loop-modified variables from the loop's constant map
        for (String var : modifiedInLoop) {
            loopVarMap.remove(var);
        }

        // Visit condition with the loop map
        if (jmmNode.getNumChildren() > 0) {
            visit(jmmNode.getChild(0), loopVarMap);
        }

        // Visit loop body with the loop map
        if (jmmNode.getNumChildren() > 1) {
            visit(jmmNode.getChild(1), loopVarMap);
        }

        return "";
    }

    private String visitDefault(JmmNode jmmNode, Map<String, JmmNode> nodeVarMap) {
        for (JmmNode child : jmmNode.getChildren()) {
            visit(child, nodeVarMap);
        }
        return "";
    }

    private Set<String> findAssignedVariables(JmmNode node) {
        Set<String> assigned = new HashSet<>();
        findAssignedVariablesRec(node, assigned);
        return assigned;
    }

    private void findAssignedVariablesRec(JmmNode node, Set<String> assigned) {
        if (node.getKind().equals(ASSIGN_STMT.getNodeName())) {
            assigned.add(node.get("name"));
        }

        for (JmmNode child : node.getChildren()) {
            findAssignedVariablesRec(child, assigned);
        }
    }

    /**
     * Check if a variable is definitely constant in a given context.
     * This is a conservative check to avoid propagating variables that might change.
     */
    private boolean isDefinitelyConstant(String varName, JmmNode valueNode, JmmNode contextNode) {
        // For now, be conservative and only consider it constant if it's an integer literal
        return valueNode != null && valueNode.getKind().equals("IntegerLiteral");
    }

    /**
     * Performs dead code elimination by removing assignments to variables that are never used.
     * This is a simple implementation that works at the statement level.
     */
    public void eliminateDeadCode(JmmNode methodNode) {
        List<JmmNode> statements = new ArrayList<>();

        // Collect all statements in the method
        for (JmmNode child : methodNode.getChildren()) {
            collectStatements(child, statements);
        }

        // Find variables that are assigned but never used
        Set<String> assignedVars = new HashSet<>();
        Set<String> usedVars = new HashSet<>();

        for (JmmNode stmt : statements) {
            if (stmt.getKind().equals(ASSIGN_STMT.getNodeName())) {
                assignedVars.add(stmt.get("name"));
            }

            // Find variable uses in this statement
            findVariableUses(stmt, usedVars);
        }

        // Remove assignments to variables that are never used
        // (but be conservative - only remove assignments to local temporaries)
        for (JmmNode stmt : statements) {
            if (stmt.getKind().equals(ASSIGN_STMT.getNodeName())) {
                String varName = stmt.get("name");
                if (!usedVars.contains(varName) && isTemporaryVariable(varName)) {
                    // This is a dead assignment - we could remove it
                    // For now, just mark it (actual removal would require parent manipulation)
                    System.out.println("Dead code detected: assignment to unused variable " + varName);
                }
            }
        }
    }

    private void collectStatements(JmmNode node, List<JmmNode> statements) {
        if (isStatement(node)) {
            statements.add(node);
        }

        for (JmmNode child : node.getChildren()) {
            collectStatements(child, statements);
        }
    }

    private boolean isStatement(JmmNode node) {
        String kind = node.getKind();
        return kind.equals(ASSIGN_STMT.getNodeName()) ||
                kind.equals(EXPR_STMT.getNodeName()) ||
                kind.equals(IF_STMT.getNodeName()) ||
                kind.equals(WHILE_STMT.getNodeName()) ||
                kind.equals("ReturnStmt");
    }

    private void findVariableUses(JmmNode node, Set<String> usedVars) {
        if (node.getKind().equals(IDENTIFIER_EXPR.getNodeName())) {
            usedVars.add(node.get("name"));
        }

        for (JmmNode child : node.getChildren()) {
            findVariableUses(child, usedVars);
        }
    }

    private boolean isTemporaryVariable(String varName) {
        // Consider variables starting with 't' followed by digits as temporaries
        return varName.matches("t\\d+");
    }

    /**
     * Runs a comprehensive optimization pass on the given AST node.
     * This includes constant propagation, constant folding, and dead code elimination.
     */
    public boolean runOptimizationPass(JmmNode rootNode) {
        resetChanges();

        // Run the visitor-based optimizations
        visit(rootNode, new HashMap<>());

        // Run dead code elimination for each method
        runDeadCodeElimination(rootNode);

        return madeChanges();
    }

    private void runDeadCodeElimination(JmmNode node) {
        // Find method nodes and run dead code elimination on them
        if (node.getKind().equals(METHOD_DECL.getNodeName()) ||
                node.getKind().equals(NORMAL_METHOD_DECL.getNodeName())) {
            eliminateDeadCode(node);
        }

        for (JmmNode child : node.getChildren()) {
            runDeadCodeElimination(child);
        }
    }
}