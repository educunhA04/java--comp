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

public class MethodCallValidator extends AnalysisVisitor {

    @Override
    public void buildVisitor() {
        addVisit(Kind.METHOD_CALL_EXPR.getNodeName(), this::visitMethodCall);
        addVisit(Kind.LOCAL_METHOD_CALL_EXPR.getNodeName(), this::visitMethodCall);
    }


    private Void visitMethodCall(JmmNode callNode, SymbolTable symbolTable) {
        String methodName = extractMethodName(callNode);
        JmmSymbolTable jmmSymbolTable = (JmmSymbolTable) symbolTable;

        // If the method is not declared in the current class, skip argument validation.
        if (!jmmSymbolTable.getMethods().contains(methodName)) {
            return null;
        }

        List<Symbol> parameters = jmmSymbolTable.getParameters(methodName);
        List<Boolean> paramVarargs = jmmSymbolTable.getParamVarargs(methodName);
        boolean hasVarargs = !paramVarargs.isEmpty() && paramVarargs.get(paramVarargs.size() - 1);
        int fixedParams = hasVarargs ? parameters.size() - 1 : parameters.size();
        int argCount = getArgumentCount(callNode);

        if (hasVarargs) {
            if (argCount < fixedParams) {
                addReport(Report.newError(Stage.SEMANTIC,
                        callNode.getLine(),
                        callNode.getColumn(),
                        "Method '" + methodName + "' requires at least " + fixedParams + " arguments.",
                        null));
            }
        } else if (argCount != parameters.size()) {
            addReport(Report.newError(Stage.SEMANTIC,
                    callNode.getLine(),
                    callNode.getColumn(),
                    "Method '" + methodName + "' expects " + parameters.size() + " arguments but got " + argCount + ".",
                    null));
        }

        return null;
    }


    private String extractMethodName(JmmNode callNode) {
        if (callNode.getKind().equals(Kind.LOCAL_METHOD_CALL_EXPR.getNodeName())) {
            return callNode.get("name");
        } else {
            return callNode.get("methodName");
        }
    }

    private int getArgumentCount(JmmNode callNode) {
        return callNode.getChildren().stream()
                .filter(child -> child.getKind().equals("ArgList"))
                .findFirst()
                .map(argList -> argList.getChildren().size())
                .orElse(0);
    }
}