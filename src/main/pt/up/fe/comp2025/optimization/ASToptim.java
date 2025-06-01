package pt.up.fe.comp2025.optimization;
import pt.up.fe.comp.jmm.ast.AJmmVisitor;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.ast.JmmNodeImpl;
import pt.up.fe.comp2025.JavammParser;
import pt.up.fe.comp2025.ast.Kind;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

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
        setDefaultVisit(this::visitDefault);
    }

    private String visitMethod(JmmNode jmmNode, Map<String, JmmNode> nodeVarMap) {
        Map<String, JmmNode> newNodeVarMap = new HashMap<>();

        // Find all variables that are modified in loops - these should not be propagated
        Set<String> loopModifiedVars = findLoopModifiedVariables(jmmNode);

        // First pass: Collect all constant assignments (but exclude loop-modified variables)
        for (JmmNode node : jmmNode.getChildren()) {
            if (node.getKind().equals(ASSIGN_STMT.getNodeName())) {
                // Only visit the right-hand side to collect constants
                visit(node.getChild(0), newNodeVarMap);
                JmmNode child = node.getChild(0);
                String varName = node.get("name");

                if (child.getKind().equals(INTEGER_LITERAL.getNodeName()) && !loopModifiedVars.contains(varName)) {
                    newNodeVarMap.put(varName, copyNode(child));
                }
            }
        }

        // Second pass: Process all nodes with complete constant knowledge
        for (JmmNode node : jmmNode.getChildren()) {
            visit(node, newNodeVarMap);
        }

        return "";
    }

    /**
     * Find all variables that are modified inside loops.
     * These variables should not be propagated as constants.
     */
    private Set<String> findLoopModifiedVariables(JmmNode methodNode) {
        Set<String> loopModifiedVars = new HashSet<>();
        findLoopModifiedVariablesRec(methodNode, loopModifiedVars, false);
        return loopModifiedVars;
    }

    private void findLoopModifiedVariablesRec(JmmNode node, Set<String> loopModifiedVars, boolean insideLoop) {
        boolean currentlyInLoop = insideLoop || node.getKind().equals(WHILE_STMT.getNodeName());

        if (currentlyInLoop && node.getKind().equals(ASSIGN_STMT.getNodeName())) {
            String varName = node.get("name");
            loopModifiedVars.add(varName);
        }

        for (JmmNode child : node.getChildren()) {
            findLoopModifiedVariablesRec(child, loopModifiedVars, currentlyInLoop);
        }
    }

    private String visitAssign(JmmNode jmmNode, Map<String, JmmNode> nodeVarMap) {
        String varName = jmmNode.get("name");
        visit(jmmNode.getChild(0), nodeVarMap);
        JmmNode child = jmmNode.getChild(0);

        if (child.getKind().equals(INTEGER_LITERAL.getNodeName())) {
            nodeVarMap.put(varName, copyNode(child));
        } else {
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

    private String visitIfStmt(JmmNode jmmNode, Map<String, JmmNode> nodeVarMap) {
        // Visit the condition first
        String conditionResult = visit(jmmNode.getChild(0), nodeVarMap);

        // Check if condition is a constant boolean
        if (conditionResult != null && !conditionResult.isEmpty()) {
            try {
                boolean conditionValue = Boolean.parseBoolean(conditionResult);

                // Create a new HashMap for each branch to maintain proper scoping
                Map<String, JmmNode> thenMap = new HashMap<>(nodeVarMap);
                Map<String, JmmNode> elseMap = new HashMap<>(nodeVarMap);

                if (conditionValue) {
                    // Condition is true - replace if with then branch
                    JmmNode thenBranch = jmmNode.getChild(1);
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
                        visit(elseBranch, elseMap);

                        // Replace the entire if statement with the else branch
                        jmmNode.replace(copyNode(elseBranch));
                        madeChanges = true;
                        return "false";
                    } else {
                        // No else branch - remove the entire if statement
                        // Create an empty block statement
                        JmmNode emptyBlock = new JmmNodeImpl(Collections.singletonList("Block"));
                        jmmNode.replace(emptyBlock);
                        madeChanges = true;
                        return "false";
                    }
                }
            } catch (Exception e) {
                // Not a valid boolean, continue with normal processing
            }
        }

        // If we can't optimize, visit all children normally with original context
        for (JmmNode child : jmmNode.getChildren()) {
            visit(child, nodeVarMap);
        }

        return "";
    }

    private String visitDefault(JmmNode jmmNode, Map<String, JmmNode> nodeVarMap) {
        for (JmmNode child : jmmNode.getChildren()) {
            visit(child, nodeVarMap);
        }
        return "";
    }

    private String visitIntegerLit(JmmNode jmmNode, Map<String, JmmNode> nodeVarMap) {
        return jmmNode.get("value");
    }

    private String visitBinary(JmmNode jmmNode, Map<String, JmmNode> nodeVarMap) {
        String op = jmmNode.get("op");

        String left = visit(jmmNode.getChild(0), nodeVarMap);
        String right = visit(jmmNode.getChild(1), nodeVarMap);
        JmmNode leftChild = jmmNode.getChild(0);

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
                default: return "";
            }

            // Replace with single literal node
            JmmNode optimizedNode = copyNode(leftChild);
            optimizedNode.put("value", String.valueOf(result));
            jmmNode.replace(optimizedNode);
            madeChanges = true;

            return String.valueOf(result);
        } catch (NumberFormatException e) {
            return "";
        }
    }
}