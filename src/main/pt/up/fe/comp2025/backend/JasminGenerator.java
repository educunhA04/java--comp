package pt.up.fe.comp2025.backend;

import org.specs.comp.ollir.*;
import org.specs.comp.ollir.tree.TreeNode;
import pt.up.fe.comp.jmm.ollir.OllirResult;
import pt.up.fe.comp.jmm.report.Report;
import pt.up.fe.specs.util.classmap.FunctionClassMap;

import java.util.ArrayList;
import java.util.List;

/**
 * Main Jasmin code generator that orchestrates the generation process.
 * Delegates specific generation tasks to specialized classes.
 */
public class JasminGenerator {

    private static final String NL = "\n";

    private final OllirResult ollirResult;
    private final List<Report> reports;
    private String code;
    private Method currentMethod;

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

        this.types = new JasminUtils(ollirResult);
        this.classGenerator = new ClassGenerator(ollirResult, this);
        this.methodGenerator = new MethodGenerator(this, types);
        this.instructionGenerator = new InstructionGenerator(this, types);

        this.generators = new FunctionClassMap<>();
        setupGenerators();
    }

    private void setupGenerators() {
        generators.put(ClassUnit.class, this::generateClassUnit);
        generators.put(Method.class, this::generateMethod);

        // Register all instruction generators
        instructionGenerator.registerInstructionGenerators(generators);
    }

    public String apply(TreeNode node) {
        var code = new StringBuilder();
        // Print the corresponding OLLIR code as a comment (optional)
        // code.append("; ").append(node).append(NL);
        code.append(generators.apply(node));
        return code.toString();
    }

    public List<Report> getReports() {
        return reports;
    }

    public String build() {
        // This way, build is idempotent
        if (code == null) {
            code = apply(ollirResult.getOllirClass());
        }
        return code;
    }

    // Getters for other classes to access shared state
    public Method getCurrentMethod() {
        return currentMethod;
    }

    public void setCurrentMethod(Method method) {
        this.currentMethod = method;
    }

    public OllirResult getOllirResult() {
        return ollirResult;
    }

    public JasminUtils getTypes() {
        return types;
    }

    // Delegate to specialized generators
    private String generateClassUnit(ClassUnit classUnit) {
        return classGenerator.generate(classUnit);
    }

    private String generateMethod(Method method) {
        return methodGenerator.generate(method);
    }
}