package pt.up.fe.comp2025.optimization;
import pt.up.fe.comp.jmm.ast.AJmmVisitor;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.ast.JmmNodeImpl;
import pt.up.fe.comp2025.JavammParser;
import pt.up.fe.comp2025.ast.Kind;

import java.util.Collections;
import java.util.HashMap;

import static pt.up.fe.comp2025.ast.Kind.*;

public class ASToptim extends AJmmVisitor<HashMap<String, JmmNode>, String> {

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
        addVisit(IF_STMT, this::visitIfStmt);
        setDefaultVisit(this::visitDefault);
    }

    private String visitMethod(JmmNode jmmNode, HashMap<String, JmmNode> nodeVarMap) {
        HashMap<String, JmmNode> newNodeVarMap = new HashMap<>();

        // First pass: Collect all constant assignments
        for (JmmNode node : jmmNode.getChildren()) {
            if (node.getKind().equals(ASSIGN_STMT.getNodeName())) {
                // Only visit the right-hand side to collect constants
                visit(node.getChild(0), newNodeVarMap);
                JmmNode child = node.getChild(0);
                if (child.getKind().equals(INTEGER_LITERAL.getNodeName())) {
                    newNodeVarMap.put(node.get("name"), copyNode(child));
                }
            }
        }

        // Second pass: Process all nodes with complete constant knowledge
        for (JmmNode node : jmmNode.getChildren()) {
            visit(node, newNodeVarMap);
        }
        return "";
    }

    private String visitAssign(JmmNode jmmNode, HashMap<String, JmmNode> nodeVarMap) {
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

    private String visitIdExpr(JmmNode jmmNode, HashMap<String, JmmNode> nodeVarMap) {
        String varName = jmmNode.get("name");
        if(!nodeVarMap.containsKey(varName)) {
            return "";
        }
        JmmNode node = copyNode(nodeVarMap.get(varName));
        jmmNode.replace(node);
        return node.get("value");
    }


    private String visitIfStmt(JmmNode jmmNode, HashMap<String, JmmNode> nodeVarMap) {
        // Visit the condition first
        String conditionResult = visit(jmmNode.getChild(0), nodeVarMap);

        // Check if condition is a constant boolean
        if (conditionResult != null && !conditionResult.isEmpty()) {
            try {
                boolean conditionValue = Boolean.parseBoolean(conditionResult);

                // Create a new HashMap for each branch to maintain proper scoping
                HashMap<String, JmmNode> thenMap = new HashMap<>(nodeVarMap);
                HashMap<String, JmmNode> elseMap = new HashMap<>(nodeVarMap);

                if (conditionValue) {
                    // Condition is true - replace if with then branch
                    JmmNode thenBranch = jmmNode.getChild(1);
                    visit(thenBranch, thenMap); // Visit with new context

                    // Replace the entire if statement with the then branch
                    jmmNode.replace(copyNode(thenBranch));
                    return "true";
                } else {
                    // Condition is false
                    if (jmmNode.getNumChildren() > 2) {
                        // Has else branch - replace if with else branch
                        JmmNode elseBranch = jmmNode.getChild(2);
                        visit(elseBranch, elseMap); // Visit with new context

                        // Replace the entire if statement with the else branch
                        jmmNode.replace(copyNode(elseBranch));
                        return "false";
                    } else {
                        // No else branch - remove the entire if statement
                        // Create an empty block statement
                        JmmNode emptyBlock = new JmmNodeImpl(Collections.singletonList("Block"));
                        jmmNode.replace(emptyBlock);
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

    private String visitDefault(JmmNode jmmNode, HashMap<String, JmmNode> nodeVarMap) {
        for (JmmNode child : jmmNode.getChildren()) {
            visit(child, nodeVarMap);
        }
        return "";
    }

    private String visitIntegerLit(JmmNode jmmNode, HashMap<String, JmmNode> nodeVarMap) {
        return jmmNode.get("value");
    }


    private String visitBinary(JmmNode jmmNode, HashMap<String, JmmNode> nodeVarMap) {
        String op = jmmNode.get("op");

        String left = visit(jmmNode.getChild(0), nodeVarMap);
        String right = visit(jmmNode.getChild(1), nodeVarMap);
        JmmNode leftChild = jmmNode.getChild(0);

        if (left == null || right == null || left.isEmpty() || right.isEmpty()) {
            return "";
        }

        if (op.equals("&&")) {
            boolean l = Boolean.parseBoolean(left);
            boolean r = Boolean.parseBoolean(right);
            boolean result = l && r;

            JmmNode optimizedNode = copyNode(leftChild);
            optimizedNode.put("value", String.valueOf(result));
            jmmNode.replace(optimizedNode);

            return String.valueOf(result);
        }

        if (op.equals("<")) {
            int l = Integer.parseInt(left);
            int r = Integer.parseInt(right);
            boolean result = l < r;


            JmmNode optimizedNode = copyNode(leftChild);
            optimizedNode.put("value", result ? "true" : "false");
            jmmNode.replace(optimizedNode);

            return result ? "true" : "false";
        }

        try {
            int l = Integer.parseInt(left);
            int r = Integer.parseInt(right);
            int result;

            switch (op) {
                case "+": result = l + r; break;
                case "-": result = l - r; break;
                case "*": result = l * r; break;
                case "/": result = l / r; break;
                default: return "";
            }

            // Replace with single literal node
            JmmNode optimizedNode = copyNode(leftChild);
            optimizedNode.put("value", String.valueOf(result));
            jmmNode.replace(optimizedNode);

            return String.valueOf(result);
        } catch (NumberFormatException e) {
            return "";
        }

    }
}
