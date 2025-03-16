package pt.up.fe.comp2025.symboltable;

import pt.up.fe.comp.jmm.analysis.table.Type;

/**
 * A custom Type that also carries vararg information.
 */
public class TypeWithVararg extends Type {

    private final boolean isVararg;

    public TypeWithVararg(String name, boolean isArray, boolean isVararg) {
        super(name, isArray);
        this.isVararg = isVararg;
    }

    public boolean isVararg() {
        return isVararg;
    }

    @Override
    public String toString() {
        return super.toString() + (isVararg ? "..." : "");
    }
}
