package pt.up.fe.comp2025.analysis.passes;

import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.report.Report;
import pt.up.fe.comp.jmm.report.Stage;
import pt.up.fe.comp2025.ast.Kind;
import pt.up.fe.comp2025.analysis.AnalysisVisitor;

import java.util.ArrayList;
import java.util.List;

public class UnresolvedClass extends AnalysisVisitor {

    @Override
    public void buildVisitor() {
        addVisit(Kind.TYPE, this::visitType);
    }

    private Void visitType(JmmNode typeNode, SymbolTable table) {
        String typeName = getTypeName(typeNode);
        if (typeName.isEmpty()) {
            return null;
        }

        // Skip built-in types or the declared class
        if (typeName.equals("int") || typeName.equals("boolean") || typeName.equals("String")
                || typeName.equals(table.getClassName())) {
            return null;
        }

        List<String> imports = table.getImports();
        boolean found = false;
        for (String imp : imports) {
            // Extract simple name from fully qualified import
            String simpleName = imp.contains(".") ? imp.substring(imp.lastIndexOf('.') + 1) : imp;
            if (typeName.equals(simpleName)) {
                found = true;
                break;
            }
        }

        if (!found) {
            addReport(Report.newError(
                    Stage.SEMANTIC,
                    typeNode.getLine(),
                    typeNode.getColumn(),
                    "Class '" + typeName + "' is not imported.",
                    null));
        }
        return null;
    }

    /**
     * Retrieves the type name from a TYPE node. If the node does not have the "name" attribute,
     * attempts to build the name by extracting the first token value from its children.
     */
    private String getTypeName(JmmNode typeNode) {
        if (typeNode.hasAttribute("name")) {
            return typeNode.get("name");
        }

        List<String> parts = new ArrayList<>();
        for (JmmNode child : typeNode.getChildren()) {
            if (child.hasAttribute("value")) {
                parts.add(child.get("value"));
            }
        }
        // For a type like "int" or a user-defined type, we assume the first token is the actual type name.
        return parts.isEmpty() ? "" : parts.get(0);
    }
}
