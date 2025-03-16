package pt.up.fe.comp2025.analysis.passes;

import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.report.Report;
import pt.up.fe.comp.jmm.report.Stage;
import pt.up.fe.comp2025.analysis.AnalysisVisitor;
import pt.up.fe.comp2025.ast.Kind;
import pt.up.fe.specs.util.SpecsCheck;

/**
 * Checks references to undeclared variables in the code.
 */
public class UndeclaredVariable extends AnalysisVisitor {

    private String currentMethod;

    @Override
    public void buildVisitor() {
        // Visit every methodDecl node
        addVisit(Kind.METHOD_DECL, this::visitMethodDecl);
        // Visit variable reference expressions
        addVisit(Kind.VAR_REF_EXPR, this::visitVarRefExpr);
    }

    /**
     * When we enter a methodDecl node, we store its name so subsequent variable references
     * know which method we are in.
     */
    private Void visitMethodDecl(JmmNode method, SymbolTable table) {
        // Ensure the method has a name
        String methodName = method.get("name");
        if(methodName == null) {
            methodName = "UnknownMethod";
            method.put("name", methodName);
        }
        this.currentMethod = methodName;
        return null;
    }

    /**
     * Checks if a variable reference is declared in the current scope (parameters, local vars, or fields).
     */
    private Void visitVarRefExpr(JmmNode varRefExpr, SymbolTable table) {
        SpecsCheck.checkNotNull(currentMethod, () -> "Expected a currentMethod to be set before var references");

        String varRefName = varRefExpr.get("name");

        boolean isParameter = table.getParameters(currentMethod).stream()
                .anyMatch(param -> param.getName().equals(varRefName));
        if (isParameter) {
            return null; // Found in parameters, so it is declared
        }

        boolean isLocalVar = table.getLocalVariables(currentMethod).stream()
                .anyMatch(local -> local.getName().equals(varRefName));
        if (isLocalVar) {
            return null; // Found in local variables
        }

        boolean isField = table.getFields().stream()
                .anyMatch(field -> field.getName().equals(varRefName));
        if (isField) {
            return null; // Found in class fields
        }

        String message = String.format("Variable '%s' does not exist in method '%s'.", varRefName, currentMethod);
        addReport(Report.newError(
                Stage.SEMANTIC,
                varRefExpr.getLine(),
                varRefExpr.getColumn(),
                message,
                null
        ));

        return null;
    }
}
