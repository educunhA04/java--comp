package pt.up.fe.comp2025.backend;

import org.specs.comp.ollir.ClassUnit;
import pt.up.fe.comp.jmm.ollir.OllirResult;

public class ClassGenerator {

    private static final String NL = "\n";

    private final OllirResult ollirResult;
    private final JasminGenerator mainGenerator;

    public ClassGenerator(OllirResult ollirResult, JasminGenerator mainGenerator) {
        this.ollirResult = ollirResult;
        this.mainGenerator = mainGenerator;
    }

    public String generate(ClassUnit classUnit) {
        var code = new StringBuilder();

        // Generate class declaration
        var className = ollirResult.getOllirClass().getClassName();
        code.append(".class ").append(className).append(NL).append(NL);

        // Set superclass (default to Object if none specified)
        var fullSuperClass = "java/lang/Object";
        if (classUnit.getSuperClass() != null && !classUnit.getSuperClass().isEmpty()) {
            fullSuperClass = classUnit.getSuperClass().replace('.', '/');
        }

        code.append(".super ").append(fullSuperClass).append(NL);

        // Generate default constructor
        code.append(generateDefaultConstructor(fullSuperClass));

        // Generate all methods except constructors
        for (var method : ollirResult.getOllirClass().getMethods()) {
            if (method.isConstructMethod()) {
                continue;
            }
            code.append(mainGenerator.apply(method));
        }

        return code.toString();
    }

    // Creates a default constructor that calls superclass constructor
    private String generateDefaultConstructor(String superClass) {
        return """
                .method public <init>()V
                    aload_0
                    invokespecial %s/<init>()V
                    return
                .end method
                """.formatted(superClass);
    }
}
