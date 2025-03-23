package pt.up.fe.comp2025.analysis.passes;

import pt.up.fe.comp.jmm.analysis.table.Symbol;
import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.report.Report;
import pt.up.fe.comp.jmm.report.Stage;
import pt.up.fe.comp2025.analysis.AnalysisVisitor;
import pt.up.fe.comp2025.ast.Kind;
import pt.up.fe.comp2025.symboltable.JmmSymbolTable;

import java.util.List;
public class VarargsSemantics extends AnalysisVisitor {
    @Override
    public void buildVisitor() {
        addVisit(Kind.NORMAL_METHOD_DECL.getNodeName(), this::validateMethodParams);
    }

    private Void validateMethodParams(JmmNode methodNode, SymbolTable symbolTable) {
        String methodName = methodNode.get("name");
        JmmSymbolTable jmmSymbolTable = (JmmSymbolTable) symbolTable;

        List<Symbol> params = jmmSymbolTable.getParameters(methodName);
        List<Boolean> paramVarargs = jmmSymbolTable.getParamVarargs(methodName);

        // Check varargs is last and only one
        int varargsIndex = -1;
        for (int i = 0; i < paramVarargs.size(); i++) {
            if (paramVarargs.get(i)) {
                if (varargsIndex != -1) {
                    addReport(Report.newError(Stage.SEMANTIC, methodNode.getLine(), methodNode.getColumn(),
                            "Multiple varargs parameters in method '" + methodName + "'", null));
                }
                varargsIndex = i;
            }
        }

        if (varargsIndex != -1 && varargsIndex != params.size() - 1) {
            addReport(Report.newError(Stage.SEMANTIC, methodNode.getLine(), methodNode.getColumn(),
                    "Varargs parameter must be the last parameter in method '" + methodName + "'", null));
        }

        return null;
    }
}