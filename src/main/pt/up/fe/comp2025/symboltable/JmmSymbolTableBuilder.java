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
                .filter(child -> child.getKind().equals(Kind.CLASS_DECL.getNodeName()))
                .findFirst();

        if (maybeClassDecl.isEmpty()) {
            reports.add(Report.newError(Stage.SEMANTIC, -1, -1,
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
        Map<String, List<Boolean>> paramVarargs = buildParamVarargs(classDecl);
        Map<String, List<Symbol>> locals = buildLocals(classDecl);

        return new JmmSymbolTable(imports, className, superClass, fields, methods,
                returnTypes, params, paramVarargs, locals);
    }

    private Map<String, List<Boolean>> buildParamVarargs(JmmNode classDecl) {
        Map<String, List<Boolean>> paramVarargsMap = new HashMap<>();

        for (JmmNode method : classDecl.getChildren()) {
            // Only process normal methods (main can't have varargs)
            if (!method.getKind().equals(Kind.NORMAL_METHOD_DECL.getNodeName())) continue;

            String methodName = method.get("name");
            List<Boolean> varargsFlags = new ArrayList<>();

            // Process parameters
            method.getChildren().stream()
                    .filter(n -> n.getKind().equals("ParamList"))
                    .flatMap(paramList -> paramList.getChildren().stream())
                    .forEach(param -> {
                        boolean isVarargs = param.getKind().equals(Kind.VARARGS_PARAM_DECL.getNodeName());
                        varargsFlags.add(isVarargs);
                    });

            paramVarargsMap.put(methodName, varargsFlags);
        }

        return paramVarargsMap;
    }

    private List<String> buildImports(JmmNode root) {
        List<String> imports = new ArrayList<>();
        for (JmmNode importDecl : root.getChildren(Kind.IMPORT_DECL.getNodeName())) {
            List<String> importParts = new ArrayList<>();
            for (JmmNode part : importDecl.getChildren(Kind.IMPORT_PART.getNodeName())) {
                importParts.add(part.get("name"));
            }
            imports.add(String.join(".", importParts));
        }
        return imports;
    }

    private List<Symbol> buildFields(JmmNode classDecl) {
        List<Symbol> fields = new ArrayList<>();
        for (JmmNode varDecl : classDecl.getChildren(Kind.VAR_DECL.getNodeName())) {
            Type type = TypeUtils.convertType(varDecl.getChild(0));
            String name = varDecl.get("name");
            fields.add(new Symbol(type, name));
        }
        return fields;
    }

    private List<String> buildMethods(JmmNode classDecl) {
        List<String> methods = new ArrayList<>();
        for (JmmNode method : classDecl.getChildren()) {
            if (method.getKind().equals(Kind.NORMAL_METHOD_DECL.getNodeName())) {
                methods.add(method.get("name"));
            } else if (method.getKind().equals(Kind.MAIN_METHOD_DECL.getNodeName())) {
                methods.add("main");
            }
        }
        return methods;
    }

    private Map<String, Type> buildReturnTypes(JmmNode classDecl) {
        Map<String, Type> returnTypes = new HashMap<>();
        for (JmmNode method : classDecl.getChildren()) {
            if (method.getKind().equals(Kind.NORMAL_METHOD_DECL.getNodeName())) {
                String name = method.get("name");
                Type returnType = TypeUtils.convertType(method.getChild(0));
                returnTypes.put(name, returnType);
            } else if (method.getKind().equals(Kind.MAIN_METHOD_DECL.getNodeName())) {
                returnTypes.put("main", new Type("void", false));
            }
        }
        return returnTypes;
    }

    private Map<String, List<Symbol>> buildParams(JmmNode classDecl) {
        Map<String, List<Symbol>> map = new HashMap<>();

        for (JmmNode method : classDecl.getChildren()) {
            String methodName;
            List<Symbol> params = new ArrayList<>();

            if (method.getKind().equals(Kind.MAIN_METHOD_DECL.getNodeName())) {
                // Handle main method parameters: String[] args
                methodName = "main";
                String argName = method.get("mainArg2");
                params.add(new Symbol(new Type("String", true), argName));
            } else if (method.getKind().equals(Kind.NORMAL_METHOD_DECL.getNodeName())) {
                // Handle normal method parameters
                methodName = method.get("name");
                JmmNode paramList = method.getChildren().stream()
                        .filter(n -> n.getKind().equals("ParamList"))
                        .findFirst()
                        .orElse(null);

                if (paramList != null) {
                    for (JmmNode param : paramList.getChildren()) {
                        boolean isVarargs = param.getKind().equals(Kind.VARARGS_PARAM_DECL.getNodeName());
                        Type type = isVarargs
                                ? new Type("int", true)
                                : TypeUtils.convertType(param.getChild(0));
                        params.add(new Symbol(type, param.get("name")));
                    }
                }
            } else {
                continue;
            }

            map.put(methodName, params);
        }

        return map;
    }

    private Map<String, List<Symbol>> buildLocals(JmmNode classDecl) {
        Map<String, List<Symbol>> map = new HashMap<>();
        for (JmmNode method : classDecl.getChildren()) {
            if (method.getKind().equals(Kind.NORMAL_METHOD_DECL.getNodeName()) ||
                    method.getKind().equals(Kind.MAIN_METHOD_DECL.getNodeName())) {
                String methodName = method.getKind().equals(Kind.MAIN_METHOD_DECL.getNodeName())
                        ? "main"
                        : method.get("name");
                List<Symbol> localList = new ArrayList<>();
                for (JmmNode varDecl : method.getChildren(Kind.VAR_DECL.getNodeName())) {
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