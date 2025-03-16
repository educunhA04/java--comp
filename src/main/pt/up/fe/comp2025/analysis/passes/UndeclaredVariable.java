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
 *
 * It assumes that:
 *  1) A 'METHOD_DECL' node has an attribute "name" with the method's name.
 *  2) A 'VAR_REF_EXPR' node has an attribute "name" with the variable's identifier.
 *  3) The symbol table provides:
 *     - getParameters(String methodName)
 *     - getLocalVariables(String methodName)
 *     - getFields()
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
        this.currentMethod = method.get("name");
        return null;
    }

    /**
     * Checks if a variable reference is declared in the current scope (parameters, local vars, or fields).
     */
    private Void visitVarRefExpr(JmmNode varRefExpr, SymbolTable table) {
        // Make sure we have some current method set
        SpecsCheck.checkNotNull(currentMethod, () -> "Expected a currentMethod to be set before var references");

        // Name of the referenced variable
        String varRefName = varRefExpr.get("name");

        // 1) Check parameters
        boolean isParameter = table.getParameters(currentMethod).stream()
                .anyMatch(param -> param.getName().equals(varRefName));
        if (isParameter) {
            return null; // Found in parameters, so it is declared
        }

        // 2) Check local variables
        boolean isLocalVar = table.getLocalVariables(currentMethod).stream()
                .anyMatch(local -> local.getName().equals(varRefName));
        if (isLocalVar) {
            return null; // Found in local variables
        }

        // 3) Check class fields
        boolean isField = table.getFields().stream()
                .anyMatch(field -> field.getName().equals(varRefName));
        if (isField) {
            return null; // Found in class fields
        }

        // 4) Not found -> error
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
