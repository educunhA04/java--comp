package pt.up.fe.comp2025.symboltable;

import pt.up.fe.comp.jmm.analysis.table.Symbol;
import pt.up.fe.comp.jmm.analysis.table.Type;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.report.Report;
import pt.up.fe.comp.jmm.report.Stage;
import pt.up.fe.specs.util.SpecsCheck;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Final implementation of the symbol table builder.
 *
 * Assumptions:
 *   - The AST is produced from a grammar where all rule names are in lowercase.
 *   - The grammar uses:
 *         classDecl : CLASS name=ID (EXTENDS superClass=ID)? OPEN_CURLY varDecl* methodDecl* CLOSE_CURLY
 *         varDecl   : type ID STATEMENT_END
 *         methodDecl: (PUBLIC)? (STATIC)? (type | VOID) ID '(' paramList? ')' '{' ... '}'
 *         paramDecl : type ID
 *         type      : INT OPEN_BRACKET CLOSE_BRACKET
 *                   | INT TRIPLE_DOTS
 *                   | BOOLEAN
 *                   | INT
 *                   | ID OPEN_BRACKET CLOSE_BRACKET
 *                   | ID
 *   - If some nodes are missing attributes (like "name"), this builder repairs them with fallback values.
 */
public class JmmSymbolTableBuilder {

    // Define constants that match your grammar's rule names
    private static final String CLASS_DECL = "classDecl";
    private static final String IMPORT_DECL = "importDecl";
    private static final String VAR_DECL = "varDecl";
    private static final String METHOD_DECL = "methodDecl";
    private static final String PARAM = "paramDecl";
    private static final String TYPE = "type";

    private final List<Report> reports = new ArrayList<>();

    public List<Report> getReports() {
        return reports;
    }

    private static Report newError(JmmNode node, String message) {
        return Report.newError(Stage.SEMANTIC, node.getLine(), node.getColumn(), message, null);
    }

    /**
     * Main entry point: builds the symbol table from the AST.
     * Assumes the AST root is the "program" node.
     */
    public JmmSymbolTable build(JmmNode root) {
        // First, repair the AST so that all nodes have required attributes.
        repairNames(root);

        // Build imports from the program node.
        List<String> importList = buildImports(root);

        // Get the class declaration node.
        List<JmmNode> classDecls = root.getChildren(CLASS_DECL);
        if (classDecls.isEmpty()) {
            reports.add(newError(root, "No classDecl node found in root"));
            return new JmmSymbolTable("NoClass", null, importList,
                    new ArrayList<>(), new ArrayList<>(),
                    new HashMap<>(), new HashMap<>(), new HashMap<>());
        }
        JmmNode classDecl = classDecls.get(0);

        // Extract the class name from the "name" attribute.
        String className = classDecl.get("name");
        if (className == null) {
            className = "UnknownClass";
            reports.add(newError(classDecl, "classDecl node has no 'name' attribute"));
        }

        // Get the optional superclass name from attribute "superClass" (as per grammar label).
        String superName = classDecl.hasAttribute("superClass") ? classDecl.get("superClass") : null;

        // Build fields, methods, return types, parameters, and local variables.
        List<Symbol> fields = buildFields(classDecl);
        List<String> methods = buildMethods(classDecl);
        Map<String, Type> returnTypes = buildReturnTypes(classDecl);
        Map<String, List<Symbol>> params = buildParams(classDecl);
        Map<String, List<Symbol>> locals = buildLocals(classDecl);

        return new JmmSymbolTable(className, superName, importList, fields, methods, returnTypes, params, locals);
    }

    // ====================================================
    // Repair Pass: Ensure Minimal Attributes are Set
    // ====================================================
    private void repairNames(JmmNode node) {
        String kind = node.getKind();
        switch (kind) {
            case IMPORT_DECL -> {
                // For importDecl, if "fqName" is missing, build from child tokens.
                if (!node.hasAttribute("fqName")) {
                    String dotted = buildDottedFromChildren(node);
                    if (dotted.isBlank()) {
                        dotted = "UNKNOWN_IMPORT";
                    }
                    node.put("fqName", dotted);
                }
            }
            case METHOD_DECL -> {
                if (!node.hasAttribute("name")) {
                    node.put("name", "UnknownMethod");
                }
            }
            case VAR_DECL -> {
                if (!node.hasAttribute("name")) {
                    node.put("name", "UnknownVar");
                }
            }
            case PARAM -> {
                if (!node.hasAttribute("name")) {
                    node.put("name", "UnknownParam");
                }
            }
            case TYPE -> {
                if (!node.hasAttribute("name")) {
                    node.put("name", "unknown");
                }
                if (!node.hasAttribute("isArray")) {
                    node.put("isArray", "false");
                }
            }
            // For classDecl, we assume the AST visitor has set "name" and possibly "superClass".
            default -> {
                // No repair needed for other node kinds.
            }
        }
        for (JmmNode child : node.getChildren()) {
            repairNames(child);
        }
    }

    /**
     * Builds a dotted name from the children of a node by concatenating their "value" attributes,
     * if present. (This is used only for ImportDecl nodes.)
     */
    private String buildDottedFromChildren(JmmNode node) {
        List<String> parts = node.getChildren().stream()
                // We assume that child nodes that hold tokens (such as IDs) have a "value" attribute.
                .map(ch -> ch.get("value"))
                .filter(Objects::nonNull)
                .filter(s -> !s.isBlank())
                .collect(Collectors.toList());
        return String.join(".", parts);
    }

    // ====================================================
    // Building the Symbol Table Contents
    // ====================================================

    private List<String> buildImports(JmmNode root) {
        List<String> imports = new ArrayList<>();
        for (JmmNode imp : root.getChildren(IMPORT_DECL)) {
            String fqName = imp.get("fqName");
            if (fqName == null) {
                fqName = "UNKNOWN_IMPORT";
            }
            imports.add(fqName);
        }
        return imports;
    }

    private List<Symbol> buildFields(JmmNode classDecl) {
        List<Symbol> fields = new ArrayList<>();
        for (JmmNode varDecl : classDecl.getChildren(VAR_DECL)) {
            // Fields are varDecl nodes whose parent is the classDecl.
            if (varDecl.getParent() == classDecl) {
                List<JmmNode> typeNodes = varDecl.getChildren(TYPE);
                Type t;
                if (typeNodes.isEmpty()) {
                    t = new Type("unknown", false);
                    reports.add(newError(varDecl, "Field varDecl has no Type child"));
                } else {
                    t = parseType(typeNodes.get(0));
                }
                String name = varDecl.get("name");
                fields.add(new Symbol(t, name));
            }
        }
        return fields;
    }

    private List<String> buildMethods(JmmNode classDecl) {
        return classDecl.getChildren(METHOD_DECL).stream()
                .map(m -> m.get("name"))
                .collect(Collectors.toList());
    }

    private Map<String, Type> buildReturnTypes(JmmNode classDecl) {
        Map<String, Type> map = new HashMap<>();
        for (JmmNode method : classDecl.getChildren(METHOD_DECL)) {
            String methodName = method.get("name");
            List<JmmNode> typeNodes = method.getChildren(TYPE);
            if (typeNodes.isEmpty()) {
                map.put(methodName, new Type("void", false));
            } else {
                map.put(methodName, parseType(typeNodes.get(0)));
            }
        }
        return map;
    }

    private Map<String, List<Symbol>> buildParams(JmmNode classDecl) {
        Map<String, List<Symbol>> map = new HashMap<>();
        for (JmmNode method : classDecl.getChildren(METHOD_DECL)) {
            String methodName = method.get("name");
            List<Symbol> paramList = new ArrayList<>();
            for (JmmNode param : method.getChildren(PARAM)) {
                List<JmmNode> tNodes = param.getChildren(TYPE);
                Type pType = tNodes.isEmpty() ? new Type("unknown", false) : parseType(tNodes.get(0));
                String pName = param.get("name");
                paramList.add(new Symbol(pType, pName));
            }
            map.put(methodName, paramList);
        }
        return map;
    }

    private Map<String, List<Symbol>> buildLocals(JmmNode classDecl) {
        Map<String, List<Symbol>> map = new HashMap<>();
        for (JmmNode method : classDecl.getChildren(METHOD_DECL)) {
            String methodName = method.get("name");
            List<Symbol> locals = new ArrayList<>();
            for (JmmNode localVar : method.getChildren(VAR_DECL)) {
                List<JmmNode> tNodes = localVar.getChildren(TYPE);
                Type localType = tNodes.isEmpty() ? new Type("unknown", false) : parseType(tNodes.get(0));
                String localName = localVar.get("name");
                locals.add(new Symbol(localType, localName));
            }
            map.put(methodName, locals);
        }
        return map;
    }

    // ====================================================
    // parseType: Converts a Type node to a Type object
    // ====================================================
    private Type parseType(JmmNode typeNode) {
        if (!typeNode.getKind().equals(TYPE)) {
            reports.add(newError(typeNode, "Expected node kind 'type', found: " + typeNode.getKind()));
            return new Type("unknown", false);
        }
        String baseName = typeNode.get("name");
        if (baseName == null) {
            baseName = "unknown";
            reports.add(newError(typeNode, "Type node missing 'name' attribute"));
        }
        boolean isArr = false;
        if (typeNode.hasAttribute("isArray")) {
            isArr = Boolean.parseBoolean(typeNode.get("isArray"));
        }
        return new Type(baseName, isArr);
    }
}
