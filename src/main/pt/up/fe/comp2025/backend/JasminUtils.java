package pt.up.fe.comp2025.backend;

import org.specs.comp.ollir.*;
import org.specs.comp.ollir.type.*;
import pt.up.fe.comp.jmm.ollir.OllirResult;
import pt.up.fe.specs.util.exceptions.NotImplementedException;

/**
 * Enhanced utility class for Jasmin code generation with comprehensive type handling
 * and access modifier support.
 */
public class JasminUtils {

    private final OllirResult ollirResult;

    public JasminUtils(OllirResult ollirResult) {
        this.ollirResult = ollirResult;
    }

    /**
     * Enhanced modifier handling for methods and fields
     */
    public String getModifier(AccessModifier accessModifier) {
        if (accessModifier == null || accessModifier == AccessModifier.DEFAULT) {
            return "";
        }
        return accessModifier.name().toLowerCase() + " ";
    }

    /**
     * Comprehensive Jasmin type conversion with support for all OLLIR types
     */
    public String getJasminType(Type type) {
        if (type == null) {
            throw new IllegalArgumentException("Type cannot be null");
        }

        if (type instanceof BuiltinType builtinType) {
            return switch (builtinType.getKind()) {
                case INT32 -> "I";
                case BOOLEAN -> "Z";
                case STRING -> "Ljava/lang/String;";
                case VOID -> "V";
                default -> throw new NotImplementedException("Builtin type: " + builtinType.getKind());
            };
        }
        else if (type instanceof ClassType classType) {
            // Convert class name to Jasmin format
            String className = classType.getName();

            // Handle common Java classes
            if ("String".equals(className) || "java.lang.String".equals(className)) {
                return "Ljava/lang/String;";
            }
            if ("Object".equals(className) || "java.lang.Object".equals(className)) {
                return "Ljava/lang/Object;";
            }

            // Convert dots to slashes for package names
            className = className.replace('.', '/');
            return "L" + className + ";";
        }
        else if (type instanceof ArrayType arrayType) {
            StringBuilder sb = new StringBuilder();

            // Add array dimension markers
            for (int i = 0; i < arrayType.getNumDimensions(); i++) {
                sb.append("[");
            }

            // Add element type
            sb.append(getJasminType(arrayType.getElementType()));
            return sb.toString();
        }
        else {
            throw new NotImplementedException("Type: " + type.getClass().getSimpleName() + " - " + type.toString());
        }
    }

    /**
     * Get the default value for a given type (used for field initialization)
     */
    public String getDefaultValue(Type type) {
        if (type instanceof BuiltinType builtinType) {
            return switch (builtinType.getKind()) {
                case INT32, BOOLEAN -> "0";
                case STRING -> "null";
                default -> "null";
            };
        } else {
            return "null";
        }
    }

    /**
     * Check if a type requires reference operations (aload/astore vs iload/istore)
     */
    public boolean isReferenceType(Type type) {
        if (type instanceof BuiltinType builtinType) {
            return switch (builtinType.getKind()) {
                case INT32, BOOLEAN -> false;
                case STRING -> true;
                case VOID -> false;
                default -> true;
            };
        } else if (type instanceof ClassType || type instanceof ArrayType) {
            return true;
        } else {
            return true; // Default to reference type for unknown types
        }
    }

    /**
     * Get the appropriate load instruction prefix for a type
     */
    public String getLoadInstruction(Type type) {
        return isReferenceType(type) ? "aload" : "iload";
    }

    /**
     * Get the appropriate store instruction prefix for a type
     */
    public String getStoreInstruction(Type type) {
        return isReferenceType(type) ? "astore" : "istore";
    }

    /**
     * Get the appropriate return instruction for a type
     */
    public String getReturnInstruction(Type type) {
        if (type instanceof BuiltinType builtinType) {
            return switch (builtinType.getKind()) {
                case INT32, BOOLEAN -> "ireturn";
                case STRING -> "areturn";
                case VOID -> "return";
                default -> "areturn";
            };
        } else {
            return "areturn";
        }
    }

    /**
     * Convert a class name from OLLIR format to Jasmin format
     */
    public String formatClassName(String className) {
        if (className == null || className.isEmpty()) {
            return "java/lang/Object";
        }

        // Handle special patterns
        if (className.startsWith("THIS(") && className.endsWith(")")) {
            className = className.substring(5, className.length() - 1);
        } else if (className.startsWith("OBJECTREF(") && className.endsWith(")")) {
            className = className.substring(10, className.length() - 1);
        }

        // Convert dots to slashes
        return className.replace('.', '/');
    }

    /**
     * Get method signature in Jasmin format
     */
    public String getMethodSignature(java.util.List<Element> parameters, Type returnType) {
        StringBuilder signature = new StringBuilder("(");

        for (Element param : parameters) {
            signature.append(getJasminType(param.getType()));
        }

        signature.append(")");
        signature.append(getJasminType(returnType));

        return signature.toString();
    }

    /**
     * Check if a type is a primitive array type
     */
    public boolean isPrimitiveArray(Type type) {
        if (type instanceof ArrayType arrayType) {
            Type elementType = arrayType.getElementType();
            return elementType instanceof BuiltinType builtinType &&
                    (builtinType.getKind() == BuiltinKind.INT32 ||
                            builtinType.getKind() == BuiltinKind.BOOLEAN);
        }
        return false;
    }

    /**
     * Get the appropriate newarray type string for primitive arrays
     */
    public String getNewArrayType(Type elementType) {
        if (elementType instanceof BuiltinType builtinType) {
            return switch (builtinType.getKind()) {
                case INT32 -> "int";
                case BOOLEAN -> "boolean";
                case STRING -> throw new IllegalArgumentException("String arrays use anewarray, not newarray");
                default -> throw new NotImplementedException("Array element type: " + builtinType.getKind());
            };
        } else {
            throw new IllegalArgumentException("Non-primitive arrays use anewarray, not newarray");
        }
    }

    /**
     * Get the size (in slots) that a type occupies on the stack or in locals
     */
    public int getTypeSize(Type type) {
        // In Java bytecode, most types occupy 1 slot, except long and double which occupy 2
        // For this implementation, we'll assume all types occupy 1 slot
        return 1;
    }

    /**
     * Check if a type can be used with iconst instructions
     */
    public boolean canUseIconst(Type type) {
        return type instanceof BuiltinType builtinType &&
                (builtinType.getKind() == BuiltinKind.INT32 ||
                        builtinType.getKind() == BuiltinKind.BOOLEAN);
    }

    /**
     * Utility method to extract clean class name from various OLLIR representations
     */
    public String extractCleanClassName(String typeString) {
        String className = typeString;

        // Remove common OLLIR wrappers
        if (className.startsWith("THIS(") && className.endsWith(")")) {
            className = className.substring(5, className.length() - 1);
        } else if (className.startsWith("OBJECTREF(") && className.endsWith(")")) {
            className = className.substring(10, className.length() - 1);
        } else if (className.startsWith("CLASS(") && className.endsWith(")")) {
            className = className.substring(6, className.length() - 1);
        }

        // Handle array notation
        if (className.contains("[]")) {
            className = className.replace("[]", "");
        }

        return className.replace('.', '/');
    }
}