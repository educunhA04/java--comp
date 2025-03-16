package pt.up.fe.comp2025.analysis.passes;

import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.report.Report;
import pt.up.fe.comp.jmm.report.Stage;
import pt.up.fe.comp2025.analysis.AnalysisVisitor;
import pt.up.fe.comp2025.ast.Kind;
import pt.up.fe.comp.jmm.analysis.table.Type;
import pt.up.fe.comp2025.ast.TypeUtils;

public class ReturnTypePass extends AnalysisVisitor {

    private String currentMethod;

    @Override
    public void buildVisitor() {
        addVisit(Kind.METHOD_DECL, this::visitMethodDecl);
        addVisit(Kind.RETURN_STMT, this::visitReturnStmt);
    }

    private Void visitMethodDecl(JmmNode method, SymbolTable table) {
        currentMethod = method.get("name");
        return null;
    }

    private Void visitReturnStmt(JmmNode returnStmt, SymbolTable table) {
        // Check if the return statement has an expression.
        if (returnStmt.getChildren().isEmpty()) {
            addReport(Report.newError(
                    Stage.SEMANTIC,
                    returnStmt.getLine(),
                    returnStmt.getColumn(),
                    "Return statement is missing an expression.",
                    null));
            return null;
        }
        // For simplicity, assume the first child is the expression.
        JmmNode expr = returnStmt.getChildren().get(0);
        // In a more complete implementation, use a type inference pass (e.g., TypeUtils.getExprType(expr)).
        // Here we assume that every expression evaluates to int.
        Type exprType = TypeUtils.newIntType();
        Type declaredType = table.getReturnType(currentMethod);
        if (!exprType.equals(declaredType)) {
            addReport(Report.newError(
                    Stage.SEMANTIC,
                    returnStmt.getLine(),
                    returnStmt.getColumn(),
                    "Return expression type (" + exprType.getName() +
                            ") is not compatible with method return type (" + declaredType.getName() + ").",
                    null));
        }
        return null;
    }
}
