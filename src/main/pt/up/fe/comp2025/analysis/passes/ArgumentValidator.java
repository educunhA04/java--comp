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

public class ArgumentValidator extends AnalysisVisitor {

    @Override
    public void buildVisitor() {
        addVisit(Kind.METHOD_CALL_EXPR.getNodeName(), this::validateCall);
        addVisit(Kind.LOCAL_METHOD_CALL_EXPR.getNodeName(), this::validateCall);
    }

    private Void validateCall(JmmNode callNode, SymbolTable table) {
        String methodName = getMethodName(callNode);
        JmmSymbolTable jmmTable = (JmmSymbolTable) table;

        // Skip validation if the method is external (not declared in this file)
        if (!jmmTable.getMethods().contains(methodName)) {
            return null;
        }

        List<Symbol> parameters = jmmTable.getParameters(methodName);
        List<Boolean> varargsFlags = jmmTable.getParamVarargs(methodName);
        boolean hasVarargs = !varargsFlags.isEmpty() && varargsFlags.get(varargsFlags.size()-1);
        int argCount = callNode.getChildren().stream()
                .filter(c -> c.getKind().equals("ArgList"))
                .findFirst()
                .map(argList -> argList.getChildren().size())
                .orElse(0);

        if (hasVarargs) {
            int fixedParams = parameters.size() - 1;
            if (argCount < fixedParams) {
                addError(callNode, methodName, fixedParams, argCount);
            }
        }
        else if (argCount != parameters.size()) {
            addError(callNode, methodName, parameters.size(), argCount);
        }

        return null;
    }

    private String getMethodName(JmmNode callNode) {
        return callNode.getKind().equals(Kind.LOCAL_METHOD_CALL_EXPR.getNodeName())
                ? callNode.get("name")
                : callNode.get("methodName");
    }

    private void addError(JmmNode node, String method, int expected, int actual) {
        addReport(Report.newError(
                Stage.SEMANTIC,
                node.getLine(),
                node.getColumn(),
                String.format("Method '%s' expects %d arguments but got %d",
                        method, expected, actual),
                null
        ));
    }
}