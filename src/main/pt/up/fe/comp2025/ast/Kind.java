package pt.up.fe.comp2025.ast;

import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.specs.util.SpecsStrings;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public enum Kind {
    PROGRAM,
    IMPORT_DECL,
    CLASS_DECL,
    EXTENDS,       // New: represents the extends clause (if produced as a node)
    VAR_DECL,
    TYPE,
    METHOD_DECL,
    PARAM,         // New: formal parameter declaration
    STMT,
    ASSIGN_STMT,
    RETURN_STMT,
    EXPR,
    BINARY_EXPR,
    INTEGER_LITERAL,
    VAR_REF_EXPR;

    private final String name;

    private Kind(String name) {
        this.name = name;
    }

    private Kind() {
        // Convert enum constant name to camelCase, e.g. VAR_DECL -> "varDecl"
        this.name = SpecsStrings.toCamelCase(name(), "_", true);
    }

    public static Kind fromString(String kind) {
        for (Kind k : Kind.values()) {
            if (k.getNodeName().equals(kind)) {
                return k;
            }
        }
        throw new RuntimeException("Could not convert string '" + kind + "' to a Kind");
    }

    public static List<String> toNodeName(Kind firstKind, Kind... otherKinds) {
        var nodeNames = new ArrayList<String>();
        nodeNames.add(firstKind.getNodeName());
        for (Kind kind : otherKinds) {
            nodeNames.add(kind.getNodeName());
        }
        return nodeNames;
    }

    public String getNodeName() {
        return name;
    }

    @Override
    public String toString() {
        return getNodeName();
    }

    public boolean check(JmmNode node) {
        return node.isInstance(this);
    }

    public void checkOrThrow(JmmNode node) {
        if (!check(node)) {
            throw new RuntimeException("Node '" + node + "' is not a '" + getNodeName() + "'");
        }
    }

    public static boolean check(JmmNode node, Kind... kindsToTest) {
        for (Kind k : kindsToTest) {
            if (k.check(node)) {
                return true;
            }
        }
        return false;
    }

    public static void checkOrThrow(JmmNode node, Kind... kindsToTest) {
        if (!check(node, kindsToTest)) {
            throw new RuntimeException("Node '" + node + "' is not any of " + Arrays.asList(kindsToTest));
        }
    }
}
