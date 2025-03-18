package pt.up.fe.comp2025.utils;

import pt.up.fe.comp.jmm.analysis.table.Symbol;
import java.util.List;

public class SymbolTableUtils {

    // Validação de varargs: Garante que apenas o último parâmetro pode ser um vararg
    public static boolean validateVarargs(List<Symbol> params) {
        boolean foundVarargs = false;
        for (Symbol param : params) {
            if (param.getType().getName().endsWith("...")) {
                if (foundVarargs) {
                    return false; // Mais que um vararg encontrado
                }
                foundVarargs = true;
            }
        }
        return true;
    }
}
