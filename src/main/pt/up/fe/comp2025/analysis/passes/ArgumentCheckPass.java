package pt.up.fe.comp2025.analysis.passes;

import pt.up.fe.comp.jmm.analysis.table.Symbol;
import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.report.Report;
import pt.up.fe.comp.jmm.report.Stage;
import pt.up.fe.comp2025.analysis.AnalysisVisitor;
import pt.up.fe.comp2025.ast.Kind;
import pt.up.fe.comp2025.symboltable.JmmSymbolTable;

import java.util.List;

public class ArgumentCheckPass extends AnalysisVisitor {

    @Override
    public void buildVisitor() {
        addVisit(Kind.METHOD_CALL_EXPR.getNodeName(), this::visitMethodCall);
        addVisit(Kind.LOCAL_METHOD_CALL_EXPR.getNodeName(), this::visitMethodCall);
    }

    private Void visitMethodCall(JmmNode callNode, SymbolTable symbolTable) {
        String methodName = extractMethodName(callNode);
        JmmSymbolTable jmmTable = (JmmSymbolTable) symbolTable;

        // If the method is not declared in the current class, skip the argument check.
        if (!jmmTable.getMethods().contains(methodName)) {
            // Optionally, you could report a separate error for "method not found".
            return null;
        }

        List<Symbol> parameters = jmmTable.getParameters(methodName);
        List<Boolean> paramVarargs = jmmTable.getParamVarargs(methodName);
        int argCount = getArgumentCount(callNode);

        boolean hasVarargs = !paramVarargs.isEmpty() && paramVarargs.get(paramVarargs.size() - 1);
        int requiredParams = hasVarargs ? parameters.size() - 1 : parameters.size();

        if (hasVarargs) {
            if (argCount < requiredParams) {
                addReport(Report.newError(Stage.SEMANTIC,
                        callNode.getLine(),
                        callNode.getColumn(),
                        "Method '" + methodName + "' requires at least " + requiredParams + " arguments",
                        null));
            }
        } else if (argCount != parameters.size()) {
            addReport(Report.newError(Stage.SEMANTIC,
                    callNode.getLine(),
                    callNode.getColumn(),
                    "Method '" + methodName + "' expects " + parameters.size() + " arguments but got " + argCount,
                    null));
        }

        return null;
    }


    private String extractMethodName(JmmNode callNode) {
        return callNode.getKind().equals(Kind.LOCAL_METHOD_CALL_EXPR.getNodeName())
                ? callNode.get("name")
                : callNode.get("methodName");
    }

    private int getArgumentCount(JmmNode callNode) {
        // Find the ArgList child node, if present.
        JmmNode argList = callNode.getChildren().stream()
                .filter(child -> child.getKind().equals("ArgList"))
                .findFirst()
                .orElse(null);
        // If the ArgList node is missing or has no children, return 0.
        if (argList == null || argList.getChildren().isEmpty()) {
            return 0;
        }
        return argList.getChildren().size();
    }

}