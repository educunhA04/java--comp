package pt.up.fe.comp2025.optimization;

import pt.up.fe.comp.jmm.analysis.JmmSemanticsResult;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.ollir.JmmOptimization;
import pt.up.fe.comp.jmm.ollir.OllirResult;
import pt.up.fe.comp2025.CompilerConfig;

import java.util.Collections;
import java.util.HashMap;

public class JmmOptimizationImpl implements JmmOptimization {

    @Override
    public OllirResult toOllir(JmmSemanticsResult semanticsResult) {
        // Retrieve symbol table and AST root
        var symbolTable = semanticsResult.getSymbolTable();
        JmmNode root = semanticsResult.getRootNode();

        // Create visitor that will generate the OLLIR code, injecting our type converter
        var visitor = new OllirGeneratorVisitor(symbolTable);

        // Visit the AST and obtain OLLIR code
        String ollirCode = visitor.visit(root);

        return new OllirResult(semanticsResult, ollirCode, Collections.emptyList());
    }

    @Override
    public JmmSemanticsResult optimize(JmmSemanticsResult semanticsResult) {
        // Get optimization configuration
        boolean optimize = CompilerConfig.getOptimize(semanticsResult.getConfig());

        if (!optimize) {
            return semanticsResult;
        }

        // Apply AST-level optimizations (constant propagation, constant folding)
        boolean changed;
        JmmNode root = semanticsResult.getRootNode();

        // Keep applying optimizations until no more changes occur (fixed point)
        do {
            ASToptim visitor = new ASToptim();
            visitor.visit(root, new HashMap<>());
            changed = false; // In a full implementation, visitor would track if changes were made
            // For now, we only run once to avoid infinite loops
            break;
        } while (changed);

        // Return the same semantics result with optimized AST
        return semanticsResult;
    }

    @Override
    public OllirResult optimize(OllirResult ollirResult) {
        // Apply OLLIR-level optimizations including register allocation
        OllirOptimizer optimizer = new OllirOptimizer();
        return optimizer.optimizeOllir(ollirResult);
    }
}