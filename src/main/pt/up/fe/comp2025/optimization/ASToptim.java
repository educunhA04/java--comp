package pt.up.fe.comp2025.optimization;
import pt.up.fe.comp.jmm.ast.AJmmVisitor;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.ast.JmmNodeImpl;
import pt.up.fe.comp2025.JavammParser;
import pt.up.fe.comp2025.ast.Kind;

import java.util.HashMap;

import static pt.up.fe.comp2025.ast.Kind.*;

public class ASToptim extends AJmmVisitor<HashMap<String, JmmNode>, String> {

    private JmmNode copy(JmmNode jmmNode) {
        JmmNodeImpl new_node = new JmmNodeImpl(jmmNode.getHierarchy());
        for (String attribute : jmmNode.getAttributes()) {
            new_node.put(attribute, jmmNode.get(attribute));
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
        setDefaultVisit(this::visitDefault);
    }

    private String visitMethod(JmmNode jmmNode, HashMap<String, JmmNode> nodeVarMap) {
        HashMap<String, JmmNode> newNodeVarMap = new HashMap<>();
        for (JmmNode node : jmmNode.getChildren()) {
            visit(node, newNodeVarMap);
        }
        return "";
    }

    private String visitIdExpr(JmmNode jmmNode, HashMap<String, JmmNode> nodeVarMap) {
        String varName = jmmNode.get("name");
        if(!nodeVarMap.containsKey(varName)) {
            return "";
        }
        JmmNode node = copy(nodeVarMap.get(varName));
        jmmNode.replace(node);
        return node.get("value");
    }

    private String visitAssign(JmmNode jmmNode, HashMap<String, JmmNode> nodeVarMap) {
        System.out.println(nodeVarMap);
        String varName = jmmNode.get("name");

        visit(jmmNode.getChild(0), nodeVarMap);
        JmmNode child = jmmNode.getChild(0);

        if (child.getKind().equals(INTEGER_LITERAL.getNodeName())) {
            nodeVarMap.put(varName, copy(child));
        }
        else {
            nodeVarMap.remove(varName);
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


        if (op.equals("<") || op.equals("&&")) {
            return "";
        }

        String left = visit(jmmNode.getChild(0), nodeVarMap);
        String right = visit(jmmNode.getChild(1), nodeVarMap);

        JmmNode leftChild = jmmNode.getChild(0);
        JmmNode rightChild = jmmNode.getChild(1);

        String result = "";

        switch (op) {
            case "+":
                result = String.valueOf(Integer.parseInt(left) + Integer.parseInt(right));
                break;
            case "-":
                result = String.valueOf(Integer.parseInt(left) - Integer.parseInt(right));
                break;
            case "*":
                result = String.valueOf(Integer.parseInt(left) * Integer.parseInt(right));
                break;
            case "/":
                result = String.valueOf(Integer.parseInt(left) / Integer.parseInt(right));
                break;
        }

        jmmNode.removeChild(1);
        leftChild.put("value", result);
        jmmNode.replace(leftChild);

        return result;
    }
}
