package pt.up.fe.comp2025.analysis.passes;

import pt.up.fe.comp.jmm.analysis.table.Symbol;
import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.report.Report;
import pt.up.fe.comp.jmm.report.Stage;
import pt.up.fe.comp2025.analysis.AnalysisVisitor;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pass to detect duplicate symbols (imports, fields, methods).
 */
public class DuplicateSymbolPass extends AnalysisVisitor {

    @Override
    public void buildVisitor() {
        // no node-specific visits; override analyze instead
    }

    @Override
    public List<Report> analyze(JmmNode root, SymbolTable table) {
        var reports = super.analyze(root, table);
        // Check duplicate imports
        Set<String> seenImps = new HashSet<>();
        for (String imp : table.getImports()) {
            if (!seenImps.add(imp)) {
                reports.add(Report.newError(
                        Stage.SEMANTIC,
                        root.getLine(), root.getColumn(),
                        "Import duplicado: '" + imp + "'", null));
            }
        }
        // Check duplicate fields
        Set<String> seenFields = new HashSet<>();
        for (Symbol f : table.getFields()) {
            if (!seenFields.add(f.getName())) {
                reports.add(Report.newError(
                        Stage.SEMANTIC,
                        root.getLine(), root.getColumn(),
                        "Campo duplicado: '" + f.getName() + "'", null));
            }
        }
        // Check duplicate methods
        Set<String> seenMethods = new HashSet<>();
        for (String m : table.getMethods()) {
            if (!seenMethods.add(m)) {
                reports.add(Report.newError(
                        Stage.SEMANTIC,
                        root.getLine(), root.getColumn(),
                        "Método duplicado: '" + m + "'", null));
            }
        }
        return reports;
    }
}
