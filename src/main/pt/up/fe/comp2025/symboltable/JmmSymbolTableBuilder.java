package pt.up.fe.comp2025.symboltable;

import pt.up.fe.comp.jmm.analysis.table.Symbol;
import pt.up.fe.comp.jmm.analysis.table.Type;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.report.Report;
import pt.up.fe.comp.jmm.report.Stage;
import pt.up.fe.comp2025.ast.Kind;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Revised symbol table builder that repairs the AST (ensuring required attributes like "name"
 * are present) and then builds the symbol table.
 */
public class JmmSymbolTableBuilder {

    // Expected node names (as produced by SpecsStrings.toCamelCase)
    private static final String IMPORT_DECL = Kind.IMPORT_DECL.getNodeName(); // "importDecl"
    private static final String VAR_DECL    = Kind.VAR_DECL.getNodeName();       // "varDecl"
    private static final String METHOD_DECL = Kind.METHOD_DECL.getNodeName();      // "methodDecl"
    private static final String TYPE        = Kind.TYPE.getNodeName();             // "type"
    private static final String CLASS_DECL  = Kind.CLASS_DECL.getNodeName();         // "classDecl"
    // For parameters, we assume the rule name is given by Kind.PARAM.
    private static final String PARAM_NODE  = Kind.PARAM.getNodeName();              // e.g., "param"

    private final List<Report> reports = new ArrayList<>();

    public List<Report> getReports() {
        return reports;
    }

    private static Report newError(JmmNode node, String message) {
        return Report.newError(Stage.SEMANTIC, node.getLine(), node.getColumn(), message, null);
    }

    /**
     * Main entry point: builds the symbol table from the AST.
     */
    public JmmSymbolTable build(JmmNode root) {
        // First, repair the AST: ensure required attributes are present.
        repairNames(root);

        // Build list of imports.
        List<String> importList = buildImports(root);

        // Recursively search for a class declaration.
        JmmNode classDecl = findClassDecl(root);
        if (classDecl == null) {
            addError(root, "No classDecl node found in AST");
            return new JmmSymbolTable("NoClass", null, importList,
                    new ArrayList<>(), new ArrayList<>(),
                    new HashMap<>(), new HashMap<>(), new HashMap<>());
        }

        // Retrieve class name.
        String className = classDecl.get("name");
        if (className == null) {
            className = "UnknownClass";
            addError(classDecl, "classDecl node has no 'name' attribute");
        }
        // Retrieve optional superclass.
        String superName = classDecl.hasAttribute("superClass") ? classDecl.get("superClass") : null;

        // Build fields, methods, return types, parameters, and local variables.
        List<Symbol> fields = buildFields(classDecl);
        List<String> methods = buildMethods(classDecl);
        Map<String, Type> returnTypes = buildReturnTypes(classDecl);
        Map<String, List<Symbol>> params = buildParams(classDecl);
        Map<String, List<Symbol>> locals = buildLocals(classDecl);

        return new JmmSymbolTable(className, superName, importList, fields, methods, returnTypes, params, locals);
    }

    /**
     * Recursively searches for a node whose kind matches "classDecl" (case-insensitive).
     */
    private JmmNode findClassDecl(JmmNode node) {
        if (node.getKind().equalsIgnoreCase(CLASS_DECL)) {
            return node;
        }
        for (JmmNode child : node.getChildren()) {
            JmmNode result = findClassDecl(child);
            if (result != null) {
                return result;
            }
        }
        return null;
    }

    /**
     * Recursively repairs nodes in the AST to ensure they have required attributes.
     */
    private void repairNames(JmmNode node) {
        String kind = node.getKind();
        if (kind.equalsIgnoreCase(IMPORT_DECL)) {
            if (!node.hasAttribute("fqName")) {
                String dotted = buildDottedFromChildren(node);
                if (dotted.isBlank()) {
                    dotted = "UNKNOWN_IMPORT";
                }
                node.put("fqName", dotted);
            }
        } else if (kind.equalsIgnoreCase(METHOD_DECL)) {
            if (!node.hasAttribute("name")) {
                node.put("name", "UnknownMethod");
            }
            if (!node.hasAttribute("returnType")) {
                List<JmmNode> typeNodes = node.getChildren(TYPE);
                if (!typeNodes.isEmpty()) {
                    String retType = typeNodes.get(0).hasAttribute("name") ? typeNodes.get(0).get("name") : "unknown";
                    node.put("returnType", retType);
                } else {
                    node.put("returnType", "void");
                }
            }
        } else if (kind.equalsIgnoreCase(VAR_DECL)) {
            if (!node.hasAttribute("name")) {
                node.put("name", "UnknownVar");
            }
        } else if (kind.equalsIgnoreCase(PARAM_NODE)) {
            if (!node.hasAttribute("name")) {
                node.put("name", "UnknownParam");
            }
        } else if (kind.equalsIgnoreCase(TYPE)) {
            if (!node.hasAttribute("name")) {
                String base = node.getChildren().stream()
                        .map(ch -> ch.get("value"))
                        .filter(val -> val != null && !val.isBlank())
                        .findFirst().orElse("unknown");
                node.put("name", base);
            }
            if (!node.hasAttribute("isArray")) {
                node.put("isArray", "false");
            }
        }
        for (JmmNode child : node.getChildren()) {
            repairNames(child);
        }
    }

    /**
     * Builds a dotted name from the children of a node by concatenating their "value" attributes.
     */
    private String buildDottedFromChildren(JmmNode node) {
        List<String> parts = node.getChildren().stream()
                .map(ch -> ch.get("value"))
                .filter(Objects::nonNull)
                .filter(s -> !s.isBlank())
                .collect(Collectors.toList());
        return String.join(".", parts);
    }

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
            if (varDecl.getParent() == classDecl) {
                List<JmmNode> typeNodes = varDecl.getChildren(TYPE);
                Type t;
                if (typeNodes.isEmpty()) {
                    t = new Type("unknown", false);
                    addError(varDecl, "Field varDecl has no Type child");
                } else {
                    t = parseType(typeNodes.get(0));
                    if (isVararg(t)) {
                        addError(varDecl, "Vararg type not allowed in field declarations");
                    }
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
            Type ret;
            if (typeNodes.isEmpty()) {
                ret = new Type("void", false);
            } else {
                ret = parseType(typeNodes.get(0));
                if (isVararg(ret)) {
                    addError(method, "Method return type cannot be vararg");
                }
            }
            map.put(methodName, ret);
        }
        return map;
    }

    private Map<String, List<Symbol>> buildParams(JmmNode classDecl) {
        Map<String, List<Symbol>> map = new HashMap<>();
        for (JmmNode method : classDecl.getChildren(METHOD_DECL)) {
            String methodName = method.get("name");
            List<Symbol> paramList = new ArrayList<>();
            List<JmmNode> paramNodes = method.getChildren(Kind.PARAM.getNodeName());
            boolean foundVararg = false;
            for (int i = 0; i < paramNodes.size(); i++) {
                JmmNode param = paramNodes.get(i);
                List<JmmNode> tNodes = param.getChildren(TYPE);
                Type pType = tNodes.isEmpty() ? new Type("unknown", false) : parseType(tNodes.get(0));
                String pName = param.get("name");
                if (isVararg(pType)) {
                    if (i != paramNodes.size() - 1) {
                        addError(param, "Vararg parameter must be the last parameter");
                    }
                    if (foundVararg) {
                        addError(param, "Only one vararg parameter allowed");
                    }
                    if (!pType.getName().equals("int")) {
                        addError(param, "Vararg type must be 'int...'");
                    }
                    foundVararg = true;
                }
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
                if (localVar.getParent() != method) continue;
                List<JmmNode> tNodes = localVar.getChildren(TYPE);
                Type localType = tNodes.isEmpty() ? new Type("unknown", false) : parseType(tNodes.get(0));
                if (isVararg(localType)) {
                    addError(localVar, "Vararg type not allowed in local variable declarations");
                }
                String localName = localVar.get("name");
                locals.add(new Symbol(localType, localName));
            }
            map.put(methodName, locals);
        }
        return map;
    }

    // region parseType

    /**
     * Converts a Type node to a Type object. This method detects vararg if the type's name ends with "..."
     * or if an attribute "isVararg" is present.
     */
    private Type parseType(JmmNode typeNode) {
        if (!typeNode.getKind().equalsIgnoreCase(TYPE)) {
            addError(typeNode, "Expected node kind 'type', found: " + typeNode.getKind());
            return new Type("unknown", false);
        }
        // Get base name.
        String baseName = "";
        if (typeNode.hasAttribute("name")) {
            baseName = typeNode.get("name");
        }
        if (baseName == null || baseName.isEmpty()) {
            baseName = typeNode.getChildren().stream()
                    .map(child -> child.get("value"))
                    .filter(val -> val != null && !val.isBlank())
                    .findFirst().orElse("unknown");
            typeNode.put("name", baseName);
        }
        boolean isArr = false;
        if (typeNode.hasAttribute("isArray")) {
            isArr = Boolean.parseBoolean(typeNode.get("isArray"));
        }
        // Detect vararg: if baseName ends with "..."
        boolean isVararg = false;
        if (baseName.endsWith("...")) {
            baseName = baseName.replace("...", "");
            isVararg = true;
        }
        if (typeNode.hasAttribute("isVararg")) {
            isVararg = Boolean.parseBoolean(typeNode.get("isVararg"));
        }
        // Return our custom type with vararg info.
        return new TypeWithVararg(baseName, isArr, isVararg);
    }

    // endregion

    // region Error Helper

    private void addError(JmmNode node, String message) {
        reports.add(Report.newError(Stage.SEMANTIC, node.getLine(), node.getColumn(), message, null));
    }

    // endregion

    // region Vararg Helper

    /**
     * Helper to check if a Type is vararg.
     */
    private boolean isVararg(Type t) {
        if (t instanceof TypeWithVararg) {
            return ((TypeWithVararg) t).isVararg();
        }
        return false;
    }

    // endregion
}
