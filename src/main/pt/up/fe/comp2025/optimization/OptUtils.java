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
        if (type == null) {
            return ".V";
        }

        StringBuilder sb = new StringBuilder();
        if (type.isArray()) {
            sb.append(".array");
        }

        switch (type.getName()) {
            case "int":
                sb.append(".i32");
                break;
            case "boolean":
                sb.append(".bool");
                break;
            case "void":
                sb.append(".V");
                break;
            case "undefined":
                sb.append(".undefined");
                break;
            default:
                sb.append(".").append(type.getName());
        }

        return sb.toString();
    }
}