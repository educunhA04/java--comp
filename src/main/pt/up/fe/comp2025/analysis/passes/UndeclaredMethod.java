package pt.up.fe.comp2025.analysis.passes;

import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.report.Report;
import pt.up.fe.comp.jmm.report.Stage;
import pt.up.fe.comp2025.analysis.AnalysisVisitor;
import pt.up.fe.specs.util.SpecsCheck;
import pt.up.fe.comp2025.ast.Kind;

public class UndeclaredMethod extends AnalysisVisitor {

    @Override
    public void buildVisitor() {
        addVisit(Kind.LOCAL_METHOD_CALL_EXPR.getNodeName(), this::visitMethodCall);
        addVisit(Kind.METHOD_CALL_EXPR.getNodeName(), this::visitMethodCall);
    }

    private Void visitMethodCall(JmmNode node, SymbolTable table) {
        String methodName;
        boolean isLocal;
        if (node.getKind().equals(Kind.LOCAL_METHOD_CALL_EXPR.getNodeName())) {
            methodName = node.get("name");
            isLocal = true;
        } else {
            methodName = node.get("methodName");
            isLocal = false;
        }

        SpecsCheck.checkNotNull(methodName, () -> "Expected method name in method call node");

        if (table.getMethods().contains(methodName)) {
            return null;
        }

        if (isLocal && table.getSuper() != null) {
            return null;
        }

        if (!isLocal && !table.getImports().isEmpty()) {
            return null;
        }

        addReport(Report.newError(Stage.SEMANTIC, node.getLine(), node.getColumn(),
                "Method '" + methodName + "' is not declared.", null));
        return null;
    }
}
