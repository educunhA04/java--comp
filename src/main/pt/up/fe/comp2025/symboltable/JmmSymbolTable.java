package pt.up.fe.comp2025.symboltable;

import pt.up.fe.comp.jmm.analysis.table.Symbol;
import pt.up.fe.comp.jmm.analysis.table.Type;
import pt.up.fe.comp2025.ast.TypeUtils;
import pt.up.fe.specs.util.SpecsCheck;
import pt.up.fe.specs.util.exceptions.NotImplementedException;

import java.util.*;
import java.util.stream.Collectors;

public class JmmSymbolTable extends AJmmSymbolTable {

    // New fields
    private final List<String> imports;     // e.g., ["java.util.List", "pt.up.fe.comp.MyClass"]
    private final String superName;         // e.g., "MySuperClass" or null if none
    private final List<Symbol> fields;      // Class‐level fields

    // Existing fields
    private final String className;
    private final List<String> methods;
    private final Map<String, Type> returnTypes;
    private final Map<String, List<Symbol>> params;
    private final Map<String, List<Symbol>> locals;

    public JmmSymbolTable(String className,
                          String superName,
                          List<String> imports,
                          List<Symbol> fields,
                          List<String> methods,
                          Map<String, Type> returnTypes,
                          Map<String, List<Symbol>> params,
                          Map<String, List<Symbol>> locals) {

        this.className = className;
        this.superName = superName;
        this.imports = imports;
        this.fields = fields;
        this.methods = methods;
        this.returnTypes = returnTypes;
        this.params = params;
        this.locals = locals;
    }

    /** Imports **/
    @Override
    public List<String> getImports() {
        return imports;
    }

    /** Class name **/
    @Override
    public String getClassName() {
        return className;
    }

    /** Super (extends) **/
    @Override
    public String getSuper() {
        return superName; // could be null or "" if no extends
    }

    /** Fields **/
    @Override
    public List<Symbol> getFields() {
        return fields;
    }

    /** Method names **/
    @Override
    public List<String> getMethods() {
        return methods;
    }

    /** Return type of a method **/
    @Override
    public Type getReturnType(String methodSignature) {
        // Just return from our map
        return returnTypes.get(methodSignature);
    }

    /** Parameters for a method **/
    @Override
    public List<Symbol> getParameters(String methodSignature) {
        return params.get(methodSignature);
    }

    /** Local variables for a method **/
    @Override
    public List<Symbol> getLocalVariables(String methodSignature) {
        return locals.get(methodSignature);
    }

    @Override
    public String toString() {
        return print();
    }
}
