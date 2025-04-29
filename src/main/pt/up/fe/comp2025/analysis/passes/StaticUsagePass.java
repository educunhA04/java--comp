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
 * Flags only class field assignments and 'this' in static main.
 */
public class StaticUsagePass extends AnalysisVisitor {

    private boolean inMain;

    @Override
    public void buildVisitor() {
        addVisit(Kind.NORMAL_METHOD_DECL.getNodeName(), this::visitMethodDecl);
        addVisit(Kind.ASSIGN_STMT.getNodeName(), this::visitAssignStmt);
        addVisit(Kind.THIS_EXPR.getNodeName(), this::visitThis);
    }

    private Void visitMethodDecl(JmmNode node, SymbolTable table) {
        inMain = "main".equals(node.get("name"));
        return null;
    }

    private Void visitAssignStmt(JmmNode node, SymbolTable table) {
        if (inMain) {
            String varName = node.get("name");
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
