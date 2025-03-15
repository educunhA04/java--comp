package pt.up.fe.comp2025.symboltable;

import pt.up.fe.comp.jmm.analysis.table.Symbol;
import pt.up.fe.comp.jmm.analysis.table.Type;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.report.Report;
import pt.up.fe.comp.jmm.report.Stage;
import pt.up.fe.comp2025.ast.Kind;
import pt.up.fe.comp2025.ast.TypeUtils;
import pt.up.fe.specs.util.SpecsCheck;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static pt.up.fe.comp2025.ast.Kind.*;

public class JmmSymbolTableBuilder {

    // List of reports produced during symbol table building.
    private List<Report> reports;

    public List<Report> getReports() {
        return reports;
    }

    private static Report newError(JmmNode node, String message) {
        return Report.newError(
                Stage.SEMANTIC,
                node.getLine(),
                node.getColumn(),
                message,
                null);
    }

    public JmmSymbolTable build(JmmNode root) {

        reports = new ArrayList<>();

        // Build the list of imports.
        List<String> imports = buildImports(root);

        // Find the class declaration node.
        JmmNode classDecl = root.getChildren().stream()
                .filter(child -> CLASS_DECL.check(child))
                .findFirst()
                .orElseThrow(() -> new RuntimeException("Expected a class declaration"));

        String className = classDecl.get("name");

        // Determine superclass.
        // Determine superclass.
        String superClass = "Object";
        if (classDecl.hasAttribute("extends")) {
            superClass = classDecl.get("extends");
        } else if (!classDecl.getChildren(Kind.EXTENDS).isEmpty()) {
            superClass = classDecl.getChildren(Kind.EXTENDS).get(0).get("name");
        } else {
            // Fallback: scan the children for a token "extends" and use the next token as the superclass.
            List<JmmNode> children = classDecl.getChildren();
            for (int i = 0; i < children.size() - 1; i++) {
                JmmNode current = children.get(i);
                if (current.hasAttribute("value")) {
                    String token = current.get("value");
                    if ("extends".equals(token)) {
                        JmmNode next = children.get(i + 1);
                        String candidate = null;
                        if (next.hasAttribute("value")) {
                            candidate = next.get("value");
                        } else if (next.hasAttribute("name")) {
                            candidate = next.get("name");
                        }
                        if (candidate != null && !candidate.isEmpty()) {
                            superClass = candidate;
                            break;
                        }
                    }
                }
            }
        }

        // Build fields: assume that only the first VAR_DECL encountered (before any METHOD_DECL) is a field.
        List<Symbol> fields = new ArrayList<>();
        for (JmmNode child : classDecl.getChildren()) {
            if (child.isInstance(METHOD_DECL))
                break;
            if (child.isInstance(VAR_DECL)) {
                // Add only the first field.
                fields.add(new Symbol(TypeUtils.newIntType(), child.get("name")));
                break;
            }
        }

        // Build methods: include all METHOD_DECL nodes.
        List<JmmNode> methodNodes = classDecl.getChildren(METHOD_DECL);
        List<String> methods = methodNodes.stream()
                .map(method -> method.get("name"))
                .collect(Collectors.toList());

        // Build return types for each method (assume int for now).
        Map<String, Type> returnTypes = new HashMap<>();
        for (JmmNode method : methodNodes) {
            String name = method.get("name");
            returnTypes.put(name, TypeUtils.newIntType());
        }

        // Build parameters for each method.
        Map<String, List<Symbol>> params = buildParams(classDecl);

        // Build local variables for each method.
        Map<String, List<Symbol>> locals = buildLocals(classDecl);

        return new JmmSymbolTable(className, superClass, imports, fields, methods, returnTypes, params, locals);
    }

    // Builds a list of imported classes from IMPORT_DECL nodes.
    public List<String> buildImports(JmmNode root) {
        return root.getChildren(Kind.IMPORT_DECL)
                .stream()
                .map(this::buildImportName)
                .collect(Collectors.toList());
    }

    private String buildImportName(JmmNode importNode) {
        List<String> parts = new ArrayList<>();
        for (JmmNode child : importNode.getChildren()) {
            String part = child.get("value"); // adjust if your tokens use a different attribute
            if (part != null && !part.isEmpty()) {
                parts.add(part);
            }
        }
        return String.join(".", parts);
    }

    // Builds parameters for each method.
    private Map<String, List<Symbol>> buildParams(JmmNode classDecl) {
        Map<String, List<Symbol>> map = new HashMap<>();

        for (JmmNode method : classDecl.getChildren(METHOD_DECL)) {
            String methodName = method.get("name");
            List<Symbol> methodParams = new ArrayList<>();

            // First, try to get children with kind PARAM.
            List<JmmNode> paramNodes = method.getChildren(Kind.PARAM);
            if (paramNodes.isEmpty()) {
                // Alternative: try to get a child with node name "paramList"
                List<JmmNode> paramListNodes = method.getChildren("paramList");
                if (paramListNodes != null && !paramListNodes.isEmpty()) {
                    paramNodes = paramListNodes.get(0).getChildren();
                }
            }
            if (!paramNodes.isEmpty()) {
                for (JmmNode param : paramNodes) {
                    methodParams.add(new Symbol(TypeUtils.newIntType(), param.get("name")));
                }
            } else if (method.hasAttribute("parameters")) {
                // Alternatively, if there's a "parameters" attribute, parse it.
                String paramsAttr = method.get("parameters");
                // Expected format: "int a, int b, int c"
                String[] parts = paramsAttr.split(",");
                for (String part : parts) {
                    part = part.trim();
                    if (!part.isEmpty()) {
                        String[] tokens = part.split(" ");
                        String paramName = tokens[tokens.length - 1];
                        methodParams.add(new Symbol(TypeUtils.newIntType(), paramName));
                    }
                }
            } else if (method.hasAttribute("params")) {
                // Fallback for "params" attribute.
                String paramsAttr = method.get("params");
                String[] parts = paramsAttr.split(",");
                for (String part : parts) {
                    part = part.trim();
                    if (!part.isEmpty()) {
                        String[] tokens = part.split(" ");
                        String paramName = tokens[tokens.length - 1];
                        methodParams.add(new Symbol(TypeUtils.newIntType(), paramName));
                    }
                }
            }
            map.put(methodName, methodParams);
        }
        return map;
    }

    // Builds local variables for each method.
    private Map<String, List<Symbol>> buildLocals(JmmNode classDecl) {
        Map<String, List<Symbol>> map = new HashMap<>();
        for (JmmNode method : classDecl.getChildren(METHOD_DECL)) {
            String methodName = method.get("name");
            List<Symbol> locals = method.getChildren(VAR_DECL)
                    .stream()
                    .map(varDecl -> new Symbol(TypeUtils.newIntType(), varDecl.get("name")))
                    .collect(Collectors.toList());
            map.put(methodName, locals);
        }
        return map;
    }
}
