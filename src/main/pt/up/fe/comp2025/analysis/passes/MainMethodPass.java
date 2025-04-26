package pt.up.fe.comp2025.analysis.passes;

import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.report.Report;
import pt.up.fe.comp.jmm.report.Stage;
import pt.up.fe.comp2025.analysis.AnalysisVisitor;
import pt.up.fe.comp2025.ast.Kind;

import java.util.List;

/**
 * Pass to validate main method signature.
 * Only checks signature if a main method is present; does not enforce its presence.
 */
public class MainMethodPass extends AnalysisVisitor {

    @Override
    public void buildVisitor() {
        addVisit(Kind.CLASS_DECL.getNodeName(), this::visitClassDecl);
    }

    private Void visitClassDecl(JmmNode classNode, SymbolTable table) {
        List<String> methods = table.getMethods();
        if (!methods.contains("main")) {
            // No main defined: skip signature checks
            return null;
        }
        // Check return type
        var rt = table.getReturnType("main");
        if (!rt.getName().equals("void") || rt.isArray()) {
            addReport(Report.newError(
                    Stage.SEMANTIC,
                    classNode.getLine(), classNode.getColumn(),
                    "main deve retornar void", null));
        }
        // Check parameters: exactly one parameter of type String[]
        var params = table.getParameters("main");
        if (params.size() != 1
                || !params.get(0).getType().getName().equals("String")
                || !params.get(0).getType().isArray()) {
            addReport(Report.newError(
                    Stage.SEMANTIC,
                    classNode.getLine(), classNode.getColumn(),
                    "main deve ter assinatura main(String[] args)", null));
        }
        return null;
    }
}
