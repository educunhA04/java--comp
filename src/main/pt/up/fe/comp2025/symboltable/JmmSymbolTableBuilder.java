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
    private Set<String> importNames = new HashSet<>();
    private Map<String, Set<String>> methodSignatures = new HashMap<>();
    private Set<String> globalFieldNames = new HashSet<>();
    private Map<String, List<Type>> methodParameterTypes = new HashMap<>();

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
            if (!method.getKind().equals(Kind.NORMAL_METHOD_DECL.getNodeName()) &&
                    !method.getKind().equals(Kind.MAIN_METHOD_DECL.getNodeName())) continue;

            String methodName = method.getKind().equals(Kind.MAIN_METHOD_DECL.getNodeName())
                    ? "main"
                    : method.get("name");
            List<Boolean> varargsFlags = new ArrayList<>();

            if (method.getKind().equals(Kind.MAIN_METHOD_DECL.getNodeName())) {
                // Main method has a special String[] parameter
                varargsFlags.add(false); // Not varargs
            } else {
                method.getChildren().stream()
                        .filter(n -> n.getKind().equals("ParamList"))
                        .flatMap(paramList -> paramList.getChildren().stream())
                        .forEach(param -> {
                            boolean isVarargs = param.getKind().equals(Kind.VARARGS_PARAM_DECL.getNodeName());
                            varargsFlags.add(isVarargs);
                        });
            }

            paramVarargsMap.put(methodName, varargsFlags);
        }

        return paramVarargsMap;
    }

    private List<String> buildImports(JmmNode root) {
        List<String> imports = new ArrayList<>();

        // Para cada importDecl no nó raiz:
        for (JmmNode importDecl : root.getChildren(Kind.IMPORT_DECL.getNodeName())) {
            List<String> parts = new ArrayList<>();

            // 1) Desce até IMPORT_PART_LIST -> IMPORT_PART
            for (JmmNode partList : importDecl.getChildren(Kind.IMPORT_PART_LIST.getNodeName())) {
                for (JmmNode part : partList.getChildren(Kind.IMPORT_PART.getNodeName())) {
                    parts.add(part.get("name"));
                }
            }

            // 2) Fallback: caso não exista lista, verifica diretamente IMPORT_PART
            if (parts.isEmpty()) {
                for (JmmNode part : importDecl.getChildren(Kind.IMPORT_PART.getNodeName())) {
                    parts.add(part.get("name"));
                }
            }

            // Monta o nome completo do import: e.g. ["java","util","List"] -> "java.util.List"
            String importName = String.join(".", parts);

            // Se já vimos este import, reporta erro; senão, adiciona à lista
            if (importNames.contains(importName)) {
                int line   = importDecl.getOptional("line").map(Integer::parseInt).orElse(-1);
                int column = importDecl.getOptional("col" ).map(Integer::parseInt).orElse(-1);
                reports.add(Report.newError(Stage.SEMANTIC, line, column,
                        "Duplicate import: " + importName, null));
            } else {
                importNames.add(importName);
                imports.add(importName);
            }
        }
        return imports;
    }

    private List<Symbol> buildFields(JmmNode classDecl) {
        List<Symbol> fields = new ArrayList<>();
        for (JmmNode varDecl : classDecl.getChildren(Kind.VAR_DECL.getNodeName())) {
            Type type = TypeUtils.convertType(varDecl.getChild(0));
            String name = varDecl.get("name");

            // Check for duplicate field names
            if (globalFieldNames.contains(name)) {
                int line = varDecl.getOptional("line").map(Integer::parseInt).orElse(-1);
                int column = varDecl.getOptional("col").map(Integer::parseInt).orElse(-1);
                reports.add(Report.newError(Stage.SEMANTIC, line, column,
                        "Duplicate field declaration: " + name, null));
            } else {
                globalFieldNames.add(name);
                fields.add(new Symbol(type, name));
            }
        }
        return fields;
    }

    // Helper method to create method signature based on name and parameter types
    private String createMethodSignature(String methodName, List<Type> paramTypes) {
        StringBuilder signature = new StringBuilder(methodName + "(");
        for (int i = 0; i < paramTypes.size(); i++) {
            Type paramType = paramTypes.get(i);
            signature.append(paramType.getName());
            if (paramType.isArray()) {
                signature.append("[]");
            }
            if (i < paramTypes.size() - 1) {
                signature.append(",");
            }
        }
        signature.append(")");
        return signature.toString();
    }

    private List<String> buildMethods(JmmNode classDecl) {
        List<String> methods = new ArrayList<>();

        for (JmmNode method : classDecl.getChildren()) {
            String methodName;
            List<Type> paramTypes = new ArrayList<>();

            // NORMAL methods
            if (method.getKind().equals(Kind.NORMAL_METHOD_DECL.getNodeName())) {
                methodName = method.get("name");

                // <-- use the Kind.PARAM_LIST constant here!
                JmmNode paramList = method.getChildren().stream()
                        .filter(n -> n.getKind().equals(Kind.PARAM_LIST.getNodeName()))
                        .findFirst()
                        .orElse(null);

                if (paramList != null) {
                    for (JmmNode param : paramList.getChildren()) {
                        boolean isVarargs = param.getKind().equals(Kind.VARARGS_PARAM_DECL.getNodeName());
                        Type t = isVarargs
                                // varargs: treat as array of the base type
                                ? new Type(TypeUtils.convertType(param.getChild(0)).getName(), true)
                                : TypeUtils.convertType(param.getChild(0));
                        paramTypes.add(t);
                    }
                }

                // MAIN method
            } else if (method.getKind().equals(Kind.MAIN_METHOD_DECL.getNodeName())) {
                methodName = "main";
                // String[] args
                paramTypes.add(new Type("String", true));

            } else {
                continue;
            }

            // keep track for later stages
            methodParameterTypes.put(methodName, paramTypes);

            // build signature and dedupe
            String signature = createMethodSignature(methodName, paramTypes);
            Set<String> sigs = methodSignatures
                    .computeIfAbsent(methodName, k -> new HashSet<>());

            if (sigs.contains(signature)) {
                // already saw this exact signature → error
                int line   = method.getOptional("line").map(Integer::parseInt).orElse(-1);
                int column = method.getOptional("col" ).map(Integer::parseInt).orElse(-1);
                reports.add(Report.newError(Stage.SEMANTIC, line, column,
                        "Duplicate method declaration with identical signature: " + signature, null));
            } else {
                // first time we see this particular signature
                sigs.add(signature);
                // only add the method name once, no matter how many overloads:
                if (!methods.contains(methodName)) {
                    methods.add(methodName);
                }
                }
        }

        return methods;
    }


    private Map<String, Type> buildReturnTypes(JmmNode classDecl) {
        Map<String, Type> returnTypes = new HashMap<>();
        for (JmmNode method : classDecl.getChildren()) {
            if (method.getKind().equals(Kind.NORMAL_METHOD_DECL.getNodeName())) {
                String name = method.get("name");
                JmmNode returnTypeNode = method.getChildren().get(0); // returnType is first child

                Type returnType;
                if (returnTypeNode.getKind().equals("VoidType")) {
                    returnType = new Type("void", false);
                } else {
                    returnType = TypeUtils.convertType(returnTypeNode.getChild(0));
                }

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
            Set<String> paramNames = new HashSet<>();

            if (method.getKind().equals(Kind.MAIN_METHOD_DECL.getNodeName())) {
                methodName = "main";
                String argName = method.get("name");
                params.add(new Symbol(new Type("String", true), argName));
                paramNames.add(argName);
            } else if (method.getKind().equals(Kind.NORMAL_METHOD_DECL.getNodeName())) {
                methodName = method.get("name");
                JmmNode paramList = method.getChildren().stream()
                        .filter(n -> n.getKind().equals("ParamList"))
                        .findFirst()
                        .orElse(null);

                if (paramList != null) {
                    for (JmmNode param : paramList.getChildren()) {
                        String paramName = param.get("name");

                        // Check for duplicate parameter names
                        if (paramNames.contains(paramName)) {
                            int line = param.getOptional("line").map(Integer::parseInt).orElse(-1);
                            int column = param.getOptional("col").map(Integer::parseInt).orElse(-1);
                            reports.add(Report.newError(Stage.SEMANTIC, line, column,
                                    "Duplicate parameter name: " + paramName, null));
                        } else {
                            paramNames.add(paramName);

                            boolean isVarargs = param.getKind().equals(Kind.VARARGS_PARAM_DECL.getNodeName());
                            Type type = isVarargs
                                    ? new Type("int", true)
                                    : TypeUtils.convertType(param.getChild(0));
                            params.add(new Symbol(type, paramName));
                        }
                    }
                }
            } else {
                continue;
            }

            // Check for method overloading - if we already have this method name, add new entry
            if (map.containsKey(methodName)) {
                List<Symbol> existingParams = map.get(methodName);
                // We don't need to check for duplicate parameters here as we're handling method overloading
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
                Set<String> localNames = new HashSet<>();

                // For main method, we need to track that it's static
                boolean isMainMethod = methodName.equals("main");

                // Add parameters to local names set to avoid duplicates with local variables
                method.getChildren().stream()
                        .filter(n -> n.getKind().equals("ParamList"))
                        .flatMap(paramList -> paramList.getChildren().stream())
                        .forEach(param -> localNames.add(param.get("name")));

                if (isMainMethod) {
                    localNames.add(method.get("name")); // Add main method's args parameter
                }

                for (JmmNode varDecl : method.getChildren(Kind.VAR_DECL.getNodeName())) {
                    String name = varDecl.get("name");

                    // Check for name conflicts with fields (but only warn, don't report error)
                    if (globalFieldNames.contains(name) && !isMainMethod) {
                        int line = varDecl.getOptional("line").map(Integer::parseInt).orElse(-1);
                        int column = varDecl.getOptional("col").map(Integer::parseInt).orElse(-1);
                        // Just a warning, not an error - field shadowing is allowed
                        // reports.add(Report.newWarning(Stage.SEMANTIC, line, column,
                        //        "Local variable shadows a field with the same name: " + name, null));
                    }

                    // Check for duplicate local variable names
                    if (localNames.contains(name)) {
                        int line = varDecl.getOptional("line").map(Integer::parseInt).orElse(-1);
                        int column = varDecl.getOptional("col").map(Integer::parseInt).orElse(-1);
                        reports.add(Report.newError(Stage.SEMANTIC, line, column,
                                "Duplicate local variable declaration: " + name, null));
                    } else {
                        localNames.add(name);
                        Type type = TypeUtils.convertType(varDecl.getChild(0));
                        localList.add(new Symbol(type, name));
                    }
                }

                map.put(methodName, localList);
            }
        }
        return map;
    }
}