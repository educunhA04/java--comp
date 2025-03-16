package pt.up.fe.comp2025.analysis.passes;

import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.analysis.table.Type;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.report.Report;
import pt.up.fe.comp.jmm.report.Stage;
import pt.up.fe.comp2025.analysis.AnalysisVisitor;
import pt.up.fe.comp2025.ast.Kind;

/**
 * Checks if a method named 'main' is declared as:
 *   public static void main(String[] <someParam>).
 */
public class CheckMainMethod extends AnalysisVisitor {

    @Override
    public void buildVisitor() {
        // We only need to visit methodDecl nodes
        addVisit(Kind.METHOD_DECL, this::visitMethodDecl);
    }

    private Void visitMethodDecl(JmmNode methodDecl, SymbolTable table) {

        // 1) Get the method name
        String methodName = methodDecl.get("name");
        // If it's not 'main', skip checks
        if (!methodName.equals("main")) {
            return null;
        }

        // 2) Check 'public' and 'static' from node attributes, e.g. "isPublic", "isStatic"
        boolean isPublic = Boolean.parseBoolean(methodDecl.getOptional("isPublic").orElse("false"));
        boolean isStatic = Boolean.parseBoolean(methodDecl.getOptional("isStatic").orElse("false"));

        if (!isPublic || !isStatic) {
            addReport(Report.newError(
                    Stage.SEMANTIC,
                    methodDecl.getLine(),
                    methodDecl.getColumn(),
                    "Main method must be declared 'public static'.",
                    null
            ));
            return null;
        }

        // 3) Check return type is 'void' (via the symbol table)
        Type retType = table.getReturnType(methodName);
        // If the table somehow didn't store it, produce an error
        if (retType == null) {
            addReport(Report.newError(
                    Stage.SEMANTIC,
                    methodDecl.getLine(),
                    methodDecl.getColumn(),
                    "Could not find the return type of 'main' in the symbol table.",
                    null
            ));
            return null;
        }

        // Main must return 'void'
        if (!retType.getName().equals("void") || retType.isArray()) {
            addReport(Report.newError(
                    Stage.SEMANTIC,
                    methodDecl.getLine(),
                    methodDecl.getColumn(),
                    "Main method must return 'void', found '" + retType.getName() +
                            (retType.isArray() ? "[]" : "") + "'.",
                    null
            ));
            return null;
        }

        // 4) Check it has exactly one parameter, of type String[]
        var params = table.getParameters(methodName);
        if (params.size() != 1) {
            addReport(Report.newError(
                    Stage.SEMANTIC,
                    methodDecl.getLine(),
                    methodDecl.getColumn(),
                    "Main method must have exactly one parameter of type String[]. Found " + params.size() + " parameter(s).",
                    null
            ));
            return null;
        }

        // The single parameter should be "String[]"
        var paramType = params.get(0).getType();
        if (!paramType.getName().equals("String") || !paramType.isArray()) {
            addReport(Report.newError(
                    Stage.SEMANTIC,
                    methodDecl.getLine(),
                    methodDecl.getColumn(),
                    "Main method parameter must be String[]. Found: '" + paramType.getName() +
                            (paramType.isArray() ? "[]" : "") + "'.",
                    null
            ));
        }

        return null;
    }
}
