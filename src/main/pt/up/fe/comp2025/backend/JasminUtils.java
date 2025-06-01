package pt.up.fe.comp2025.backend;

import org.specs.comp.ollir.*;
import org.specs.comp.ollir.type.*;
import pt.up.fe.comp.jmm.ollir.OllirResult;
import pt.up.fe.specs.util.exceptions.NotImplementedException;

public class JasminUtils {

    private final OllirResult ollirResult;

    public JasminUtils(OllirResult ollirResult) {
        this.ollirResult = ollirResult;
    }

    // Convert OLLIR access modifier to Jasmin format
    public String getModifier(AccessModifier accessModifier) {
        if (accessModifier == null || accessModifier == AccessModifier.DEFAULT) {
            return "";
        }
        return accessModifier.name().toLowerCase() + " ";
    }

    // Convert OLLIR types to Jasmin type descriptors
    public String getJasminType(Type type) {
        if (type == null) {
            throw new IllegalArgumentException("Type cannot be null");
        }

        if (type instanceof BuiltinType builtinType) {
            return switch (builtinType.getKind()) {
                case INT32 -> "I";          // int
                case BOOLEAN -> "Z";        // boolean
                case STRING -> "Ljava/lang/String;";  // String
                case VOID -> "V";           // void
                default -> throw new NotImplementedException("Builtin type: " + builtinType.getKind());
            };
        }
        else if (type instanceof ClassType classType) {
            String className = classType.getName();

            // Handle common Java classes
            if ("String".equals(className) || "java.lang.String".equals(className)) {
                return "Ljava/lang/String;";
            }
            if ("Object".equals(className) || "java.lang.Object".equals(className)) {
                return "Ljava/lang/Object;";
            }

            // Convert package notation to path notation
            className = className.replace('.', '/');
            return "L" + className + ";";
        }
        else if (type instanceof ArrayType arrayType) {
            StringBuilder sb = new StringBuilder();

            // Add array dimension indicators
            for (int i = 0; i < arrayType.getNumDimensions(); i++) {
                sb.append("[");
            }

            // Add element type descriptor
            sb.append(getJasminType(arrayType.getElementType()));
            return sb.toString();
        }
        else {
            throw new NotImplementedException("Type: " + type.getClass().getSimpleName() + " - " + type.toString());
        }
    }
}
