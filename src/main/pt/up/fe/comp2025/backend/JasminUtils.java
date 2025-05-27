package pt.up.fe.comp2025.backend;

import org.specs.comp.ollir.*;
import org.specs.comp.ollir.type.*;
import pt.up.fe.comp.jmm.ollir.OllirResult;
import pt.up.fe.specs.util.SpecsCheck;
import pt.up.fe.specs.util.exceptions.NotImplementedException;

import java.util.HashMap;
import java.util.Map;

public class JasminUtils {

    private final OllirResult ollirResult;

    public JasminUtils(OllirResult ollirResult) {
        // Can be useful to have if you expand this class with more methods
        this.ollirResult = ollirResult;
    }


    public String getModifier(AccessModifier accessModifier) {
        return accessModifier != AccessModifier.DEFAULT ?
                accessModifier.name().toLowerCase() + " " :
                "";
    }

    public String getJasminType(Type type) {
        if (type instanceof BuiltinType builtinType) {
            switch (builtinType.getKind()) {
                case INT32:
                    return "I";
                case BOOLEAN:
                    return "Z";
                case STRING:
                    return "Ljava/lang/String;";
                case VOID:
                    return "V";
                default:
                    throw new NotImplementedException(builtinType.getKind());
            }
        } else if (type instanceof ClassType classType) {
            // Converte nome de classe para formato Jasmin
            return "L" + classType.getName().replace('.', '/') + ";";
        } else if (type instanceof ArrayType arrayType) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < arrayType.getNumDimensions(); i++) {
                sb.append("[");
            }
            sb.append(getJasminType(arrayType.getElementType()));
            return sb.toString();
        } else {
            throw new NotImplementedException(type.getClass());
        }
    }


}
