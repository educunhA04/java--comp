package pt.up.fe.comp2025.symboltable;

import pt.up.fe.comp.jmm.analysis.table.Symbol;
import pt.up.fe.comp.jmm.analysis.table.Type;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.report.Report;
import pt.up.fe.comp.jmm.report.Stage;
import pt.up.fe.comp2025.ast.Kind;
import pt.up.fe.comp2025.ast.TypeUtils;

import java.util.*;

public class JmmSymbolTableBuilder {

    private final List<Report> reports = new ArrayList<>();

    public List<Report> getReports() {
        return reports;
    }

    public JmmSymbolTable build(JmmNode root) {
        List<String> imports = buildImports(root);

        Optional<JmmNode> maybeClassDecl = root.getChildren().stream()
                .filter(child -> Kind.CLASS_DECL.check(child))
                .findFirst();

        if (maybeClassDecl.isEmpty()) {
            reports.add(Report.newError(pt.up.fe.comp.jmm.report.Stage.SEMANTIC, -1, -1,
                    "No class declaration found in AST", null));
            throw new RuntimeException("No class declaration found in AST");
        }

        JmmNode classDecl = maybeClassDecl.get();
        String className = classDecl.get("name");
        String superClass = classDecl.hasAttribute("superClass") ? classDecl.get("superClass") : null;

        List<Symbol> fields = buildFields(classDecl);
        List<String> methods = buildMethods(classDecl);
        Map<String, Type> returnTypes = buildReturnTypes(classDecl);
        Map<String, List<Symbol>> params = buildParams(classDecl);
        Map<String, List<Symbol>> locals = buildLocals(classDecl);

        return new JmmSymbolTable(imports, className, superClass, fields, methods, returnTypes, params, locals);
    }

    private List<String> buildImports(JmmNode root) {
        List<String> imports = new ArrayList<>();
        for (JmmNode importDecl : root.getChildren("ImportDecl")) {
            List<String> importParts = new ArrayList<>();
            for (JmmNode part : importDecl.getChildren("ImportPart")) {
                importParts.add(part.get("name"));
            }
            imports.add(String.join(".", importParts));
        }
        return imports;
    }

    private List<Symbol> buildFields(JmmNode classDecl) {
        List<Symbol> fields = new ArrayList<>();
        for (JmmNode varDecl : classDecl.getChildren("VarDecl")) {
            Type type = TypeUtils.convertType(varDecl.getChild(0));
            String name = varDecl.get("name");
            fields.add(new Symbol(type, name));
        }
        return fields;
    }

    private List<String> buildMethods(JmmNode classDecl) {
        List<String> methods = new ArrayList<>();
        for (JmmNode method : classDecl.getChildren()) {
            if (method.getKind().equals("NormalMethodDecl")) {
                methods.add(method.get("name"));
            } else if (method.getKind().equals("MainMethodDecl")) {
                methods.add("main");
            }
        }
        return methods;
    }

    private Map<String, Type> buildReturnTypes(JmmNode classDecl) {
        Map<String, Type> returnTypes = new HashMap<>();
        for (JmmNode method : classDecl.getChildren()) {
            if (method.getKind().equals("NormalMethodDecl")) {
                String name = method.get("name");
                Type returnType = TypeUtils.convertType(method.getChild(0));
                returnTypes.put(name, returnType);
            } else if (method.getKind().equals("MainMethodDecl")) {
                returnTypes.put("main", new Type("void", false));
            }
        }
        return returnTypes;
    }

    private void validateNoDuplicates(List<?> elements, String elementType) {
        Set<Object> uniqueElements = new HashSet<>();
        for (Object elem : elements) {
            if (!uniqueElements.add(elem)) {
                reports.add(Report.newError(pt.up.fe.comp.jmm.report.Stage.SEMANTIC, -1, -1,
                        elementType + " duplication found: " + elem, null));
            }
        }
    }


    private Map<String, List<Symbol>> buildParams(JmmNode classDecl) {
        Map<String, List<Symbol>> map = new HashMap<>();

        for (JmmNode method : classDecl.getChildren()) {
            if (!method.getKind().equals("NormalMethodDecl") && !method.getKind().equals("MainMethodDecl"))
                continue;

            String methodName = method.getKind().equals("MainMethodDecl") ? "main" : method.get("name");
            List<Symbol> paramList = new ArrayList<>();

            // Verificação se o nó ParamList existe e percorre corretamente os nós ParamDecl
            for (JmmNode paramListNode : method.getChildren("ParamList")) {
                for (JmmNode param : paramListNode.getChildren("ParamDecl")) {
                    Type type = TypeUtils.convertType(param.getChild(0));
                    String name = param.get("name");

                    paramList.add(new Symbol(type, name));
                }
            }

            map.put(methodName, paramList);
        }

        return map;
    }


    private Map<String, List<Symbol>> buildLocals(JmmNode classDecl) {
        Map<String, List<Symbol>> map = new HashMap<>();
        for (JmmNode method : classDecl.getChildren()) {
            if (method.getKind().equals("NormalMethodDecl") || method.getKind().equals("MainMethodDecl")) {
                String methodName = method.getKind().equals("MainMethodDecl") ? "main" : method.get("name");
                List<Symbol> localList = new ArrayList<>();
                for (JmmNode varDecl : method.getChildren("VarDecl")) {
                    Type type = TypeUtils.convertType(varDecl.getChild(0));
                    String name = varDecl.get("name");
                    localList.add(new Symbol(type, name));
                }
                map.put(methodName, localList);
            }
        }
        return map;
    }
}