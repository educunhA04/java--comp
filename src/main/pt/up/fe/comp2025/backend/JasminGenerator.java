package pt.up.fe.comp2025.backend;

import org.specs.comp.ollir.*;
import org.specs.comp.ollir.tree.TreeNode;
import pt.up.fe.comp.jmm.ollir.OllirResult;
import pt.up.fe.comp.jmm.report.Report;
import pt.up.fe.specs.util.classmap.FunctionClassMap;

import java.util.ArrayList;
import java.util.List;

public class JasminGenerator {

    private static final String NL = "\n";

    private final OllirResult ollirResult;
    private final List<Report> reports;
    private String code;
    private Method currentMethod;

    // Helper components
    private final JasminUtils types;
    private final ClassGenerator classGenerator;
    private final MethodGenerator methodGenerator;
    private final InstructionGenerator instructionGenerator;
    private final FunctionClassMap<TreeNode, String> generators;

    public JasminGenerator(OllirResult ollirResult) {
        this.ollirResult = ollirResult;
        this.reports = new ArrayList<>();
        this.code = null;
        this.currentMethod = null;

        // Initialize helper components
        this.types = new JasminUtils(ollirResult);
        this.classGenerator = new ClassGenerator(ollirResult, this);
        this.methodGenerator = new MethodGenerator(this, types);
        this.instructionGenerator = new InstructionGenerator(this, types);

        // Set up code generation dispatch table
        this.generators = new FunctionClassMap<>();
        setupGenerators();
    }

    // Register generators for different OLLIR node types
    private void setupGenerators() {
        generators.put(ClassUnit.class, this::generateClassUnit);
        generators.put(Method.class, this::generateMethod);

        // Register instruction generators
        instructionGenerator.registerInstructionGenerators(generators);
    }

    // Main dispatch method for code generation
    public String apply(TreeNode node) {
        var code = new StringBuilder();
        code.append(generators.apply(node));
        return code.toString();
    }

    public List<Report> getReports() {
        return reports;
    }

    // Build complete Jasmin code
    public String build() {
        if (code == null) {
            code = apply(ollirResult.getOllirClass());
        }
        return code;
    }

    // Track current method for context-dependent generation
    public Method getCurrentMethod() {
        return currentMethod;
    }

    public void setCurrentMethod(Method method) {
        this.currentMethod = method;
    }

    public OllirResult getOllirResult() {
        return ollirResult;
    }

    // Delegate class generation to ClassGenerator
    private String generateClassUnit(ClassUnit classUnit) {
        return classGenerator.generate(classUnit);
    }

    // Delegate method generation to MethodGenerator
    private String generateMethod(Method method) {
        return methodGenerator.generate(method);
    }
}
