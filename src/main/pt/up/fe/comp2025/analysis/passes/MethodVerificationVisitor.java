package pt.up.fe.comp2025.analysis.passes;

import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.report.Report;
import pt.up.fe.comp.jmm.report.Stage;
import pt.up.fe.comp2025.analysis.AnalysisVisitor;
import pt.up.fe.comp2025.ast.Kind;

import java.util.List;

/**
 * Optionally verifies that method call expressions refer to declared methods.
 * This version heuristically searches EXPR nodes for a method call pattern.
 */
public class MethodVerificationVisitor extends AnalysisVisitor {

    private String currentClass;
    private String currentMethod;

    @Override
    public void buildVisitor() {
        addVisit(Kind.CLASS_DECL, this::visitClassDecl);
        addVisit(Kind.METHOD_DECL, this::visitMethodDecl);
        // Visit every expression node; we try to detect method calls within EXPR.
        addVisit(Kind.EXPR, this::visitExpr);
    }

    private Void visitClassDecl(JmmNode classDecl, SymbolTable table) {
        currentClass = classDecl.get("name");
        return null;
    }

    private Void visitMethodDecl(JmmNode methodDecl, SymbolTable table) {
        currentMethod = methodDecl.get("name");
        return null;
    }

    private Void visitExpr(JmmNode expr, SymbolTable table) {
        // Heuristic: if the expression contains a DOT_OPERATOR and an ID that follows with parentheses,
        // we assume it's a method call.
        List<JmmNode> children = expr.getChildren();
        for (int i = 0; i < children.size(); i++) {
            JmmNode child = children.get(i);
            if (child.getKind().equals("dotOperator")) {
                // Check if next child is an identifier that might represent a method.
                if (i + 1 < children.size()) {
                    JmmNode possibleMethod = children.get(i + 1);
                    // Use your own logic or naming conventions to decide if this is a method call.
                    // For example, you could check if the node's value starts with a lowercase letter.
                    String methodName = possibleMethod.get("value");
                    if (methodName != null && !table.getMethods().contains(methodName)) {
                        String message = String.format("Method '%s' is not declared in class '%s'.", methodName, currentClass);
                        addReport(Report.newError(Stage.SEMANTIC, expr.getLine(), expr.getColumn(), message, null));
                    }
                }
            }
        }
        return null;
    }
}
