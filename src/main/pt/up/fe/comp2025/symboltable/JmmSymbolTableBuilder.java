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
        Map<String, List<Symbol>> locals = buildLocals(classDecl);

        return new JmmSymbolTable(imports, className, superClass, fields, methods, returnTypes, params, locals);
    }

    private List<String> buildImports(JmmNode root) {
        List<String> imports = new ArrayList<>();
        // Each importDecl has an importPartList node
        for (JmmNode importDecl : root.getChildren(Kind.IMPORT_DECL.getNodeName())) {
            List<String> importParts = new ArrayList<>();
            // Get the importPartList node
            var lists = importDecl.getChildren(Kind.IMPORT_PART_LIST.getNodeName());
            if (!lists.isEmpty()) {
                JmmNode list = lists.get(0);
                // Now collect each importPart within importPartList
                for (JmmNode part : list.getChildren(Kind.IMPORT_PART.getNodeName())) {
                    importParts.add(part.get("name"));
                }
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
        for (JmmNode method : classDecl.getChildren(Kind.NORMAL_METHOD_DECL.getNodeName())) {
            methods.add(method.get("name"));
        }
        return methods;
    }

    private Map<String, Type> buildReturnTypes(JmmNode classDecl) {
        Map<String, Type> returnTypes = new HashMap<>();
        for (JmmNode method : classDecl.getChildren(Kind.NORMAL_METHOD_DECL.getNodeName())) {
            String name = method.get("name");
            Type returnType = TypeUtils.convertType(method.getChild(0));
            returnTypes.put(name, returnType);
        }
        return returnTypes;
    }

    private Map<String, List<Symbol>> buildParams(JmmNode classDecl) {
        Map<String, List<Symbol>> map = new HashMap<>();
        for (JmmNode method : classDecl.getChildren(Kind.NORMAL_METHOD_DECL.getNodeName())) {
            String methodName = method.get("name");
            List<Symbol> paramList = new ArrayList<>();
            for (JmmNode paramListNode : method.getChildren(Kind.PARAM_LIST.getNodeName())) {
                // Process normal parameters
                for (JmmNode paramNode : paramListNode.getChildren(Kind.NORMAL_PARAM_DECL.getNodeName())) {
                    Type type = TypeUtils.convertType(paramNode.getChild(0));
                    String name = paramNode.get("name");
                    paramList.add(new Symbol(type, name));
                }

                // Process varargs parameters - must be the last parameter
                for (JmmNode paramNode : paramListNode.getChildren(Kind.VARARGS_PARAM_DECL.getNodeName())) {
                    Type baseType = TypeUtils.convertType(paramNode.getChild(0));
                    // Add the "..." suffix to the type name to mark it as varargs
                    String varargTypeName = baseType.getName();
                    if (!varargTypeName.endsWith("...")) {
                        varargTypeName += "...";
                    }
                    // Always set isArray to true for varargs parameters
                    Type varargType = new Type(varargTypeName, true);
                    String name = paramNode.get("name");
                    paramList.add(new Symbol(varargType, name));
                }
            }
            map.put(methodName, paramList);
        }
        return map;
    }

    private Map<String, List<Symbol>> buildLocals(JmmNode classDecl) {
        Map<String, List<Symbol>> map = new HashMap<>();
        for (JmmNode method : classDecl.getChildren(Kind.NORMAL_METHOD_DECL.getNodeName())) {
            String methodName = method.get("name");
            List<Symbol> localList = new ArrayList<>();
            for (JmmNode varDecl : method.getChildren(Kind.VAR_DECL.getNodeName())) {
                Type type = TypeUtils.convertType(varDecl.getChild(0));
                String name = varDecl.get("name");
                localList.add(new Symbol(type, name));
            }
            map.put(methodName, localList);
        }
        return map;
    }
}