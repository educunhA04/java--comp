package pt.up.fe.comp2025.analysis.passes;

import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.report.Report;
import pt.up.fe.comp.jmm.report.Stage;
import pt.up.fe.comp2025.ast.Kind;
import pt.up.fe.comp2025.analysis.AnalysisVisitor;

/**
 * Analysis pass for validating import declarations.
 */
public class ImportPass extends AnalysisVisitor {

    @Override
    public void buildVisitor() {
        // Use the string directly if tests are matching on "importDecl",
        // or use Kind.IMPORT_DECL if your AST nodes were updated accordingly.
        addVisit("importDecl", this::visitImportDecl);
    }

    private Void visitImportDecl(JmmNode importNode, SymbolTable table) {
        // Only report if the "name" attribute is missing or empty.
        String importName = importNode.get("name");
        if (importName == null || importName.isBlank()) {
            addReport(Report.newError(
                    Stage.SEMANTIC,
                    importNode.getLine(),
                    importNode.getColumn(),
                    "Import declaration is missing a valid 'name' attribute.",
                    null));
        }
        return null;
    }
}
