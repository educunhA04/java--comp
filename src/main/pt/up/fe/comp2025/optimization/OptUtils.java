package pt.up.fe.comp2025.optimization;

import pt.up.fe.comp.jmm.analysis.table.Type;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp2025.ast.TypeUtils;

/**
 * Utility methods for OLLIR code generation.
 */
public class OptUtils {
    private final TypeUtils types;

    public OptUtils(TypeUtils types) {
        this.types = types;
    }

    /**
     * Converts a JMM type to its OLLIR representation suffix.
     */
    public String toOllirType(JmmNode typeNode) {
        Type type = types.convertType(typeNode);
        return toOllirType(type);
    }

    /**
     * Converts a Type object to its OLLIR representation suffix.
     */
    public String toOllirType(Type type) {
        if (type == null) return ".V"; // Default to void if type is null

        String typeName = type.getName();
        boolean isArray = type.isArray();

        // Handle primitive types
        if (typeName.equals("int")) {
            return isArray ? ".array.i32" : ".i32";
        }
        if (typeName.equals("boolean")) {
            return isArray ? ".array.bool" : ".bool";
        }
        if (typeName.equals("void")) {
            return ".V";
        }

        // Handle array of classes
        if (isArray) {
            return ".array." + typeName;
        }

        // Handle array type notation in name (e.g., "int[]")
        if (typeName.endsWith("[]")) {
            String baseName = typeName.substring(0, typeName.length() - 2);
            if (baseName.equals("int")) {
                return ".array.i32";
            }
            if (baseName.equals("boolean")) {
                return ".array.bool";
            }
            return ".array." + baseName;
        }

        // Handle class types
        return "." + typeName;
    }
}