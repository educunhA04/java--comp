package pt.up.fe.comp2025.backend;

import org.specs.comp.ollir.ClassUnit;
import pt.up.fe.comp.jmm.ollir.OllirResult;

/**
 * Handles generation of class-level Jasmin code including class declaration,
 * superclass, and default constructor.
 */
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

        // Generate class name
        var className = ollirResult.getOllirClass().getClassName();
        code.append(".class ").append(className).append(NL).append(NL);

        // Support for 'extends' - check if class has a superclass
        var fullSuperClass = "java/lang/Object";
        if (classUnit.getSuperClass() != null && !classUnit.getSuperClass().isEmpty()) {
            fullSuperClass = classUnit.getSuperClass().replace('.', '/');
        }

        code.append(".super ").append(fullSuperClass).append(NL);

        // Generate default constructor
        code.append(generateDefaultConstructor(fullSuperClass));

        // Generate code for all other methods
        for (var method : ollirResult.getOllirClass().getMethods()) {
            // Ignore constructor, since there is always one constructor
            // that receives no arguments, and has been already added previously
            if (method.isConstructMethod()) {
                continue;
            }
            code.append(mainGenerator.apply(method));
        }

        return code.toString();
    }

    private String generateDefaultConstructor(String superClass) {
        return """
                ;default constructor
                .method public <init>()V
                    aload_0
                    invokespecial %s/<init>()V
                    return
                .end method
                """.formatted(superClass);
    }
}