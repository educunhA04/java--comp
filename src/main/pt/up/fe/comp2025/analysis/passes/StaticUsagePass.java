package pt.up.fe.comp2025.analysis.passes;

import pt.up.fe.comp.jmm.analysis.table.Symbol;
import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.report.Report;
import pt.up.fe.comp.jmm.report.Stage;
import pt.up.fe.comp2025.analysis.AnalysisVisitor;
import pt.up.fe.comp2025.ast.Kind;

/**
 * Pass to forbid instance usage in static main.
 * Only flags references to class fields and 'this' inside main.
 */
public class StaticUsagePass extends AnalysisVisitor {

    private boolean inMain;

    @Override
    public void buildVisitor() {
        addVisit(Kind.NORMAL_METHOD_DECL.getNodeName(), this::visitMethodDecl);
        addVisit(Kind.VAR_REF_EXPR.getNodeName(), this::visitVarRef);
        addVisit(Kind.THIS_EXPR.getNodeName(), this::visitThis);
    }

    private Void visitMethodDecl(JmmNode node, SymbolTable table) {
        inMain = node.get("name").equals("main");
        return null;
    }

    private Void visitVarRef(JmmNode node, SymbolTable table) {
        if (inMain) {
            String varName = node.get("name");
            // only fields are forbidden in static main
            boolean isLocal = table.getLocalVariables("main").stream()
                    .anyMatch(v -> v.getName().equals(varName));
            boolean isParam = table.getParameters("main").stream()
                    .anyMatch(p -> p.getName().equals(varName));
            boolean isField = table.getFields().stream()
                    .anyMatch(f -> f.getName().equals(varName));
            if (isField) {
                addReport(Report.newError(
                        Stage.SEMANTIC,
                        node.getLine(), node.getColumn(),
                        "Não pode usar variável de instância '" + varName + "' em static main", null));
            }
        }
        return null;
    }

    private Void visitThis(JmmNode node, SymbolTable table) {
        if (inMain) {
            addReport(Report.newError(
                    Stage.SEMANTIC,
                    node.getLine(), node.getColumn(),
                    "Não pode usar 'this' em static main", null));
        }
        return null;
    }
}
