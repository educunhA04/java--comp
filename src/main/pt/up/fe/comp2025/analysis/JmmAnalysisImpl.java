package pt.up.fe.comp2025.analysis;

import pt.up.fe.comp.jmm.analysis.JmmAnalysis;
import pt.up.fe.comp.jmm.analysis.JmmSemanticsResult;
import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.ast.JmmNodeImpl;
import pt.up.fe.comp.jmm.parser.JmmParserResult;
import pt.up.fe.comp.jmm.report.Report;
import pt.up.fe.comp.jmm.report.ReportType;
import pt.up.fe.comp.jmm.report.Stage;
import pt.up.fe.comp2025.analysis.passes.*;
import pt.up.fe.comp2025.ast.Kind;
import pt.up.fe.comp2025.symboltable.JmmSymbolTableBuilder;

import java.util.ArrayList;
import java.util.List;

/**
 * Implementation of the semantic analysis stage.
 */
public class JmmAnalysisImpl implements JmmAnalysis {


    /**
     * Analysis passes that will be applied to the AST.
     *
     * @param table
     * @return
     */
    private List<AnalysisVisitor> buildPasses(SymbolTable table) {
        return List.of(new UndeclaredVariable());
    }

    @Override
    public JmmSemanticsResult buildSymbolTable(JmmParserResult parserResult) {
        JmmNode rootNode = parserResult.getRootNode();

        var symbolTableBuilder = new JmmSymbolTableBuilder();
        SymbolTable table = symbolTableBuilder.build(rootNode);

        List<Report> reports = symbolTableBuilder.getReports();

        return new JmmSemanticsResult(parserResult, table, reports);
    }

    @Override
    public JmmSemanticsResult semanticAnalysis(JmmSemanticsResult semanticsResult) {

        var table = semanticsResult.getSymbolTable();

        var reports = new ArrayList<Report>();


        var analysisVisitors = buildPasses(table);

        var rootNode = semanticsResult.getRootNode();

        // Verificação direta para Varargs
        for (JmmNode method : rootNode.getChildren("MethodDeclaration")) {
            List<JmmNode> params = method.getChildren("Param");

            boolean varargsEncontrado = false;
            for (int i = 0; i < params.size(); i++) {
                JmmNode param = params.get(i);

                // Identifica se é um parâmetro varargs
                if (param.get("type").equals("int...")) {
                    if (varargsEncontrado) {
                        reports.add(Report.newError(
                                Stage.SEMANTIC,
                                param.getLine(),
                                param.getColumn(),
                                "Apenas um parâmetro pode ser varargs.",
                                null
                        ));
                    }

                    // Verificar se o parâmetro varargs não é o último
                    if (i != params.size() - 1) {
                        reports.add(Report.newError(
                                Stage.SEMANTIC,
                                param.getLine(),
                                param.getColumn(),
                                "O parâmetro varargs deve ser o último na lista de parâmetros.",
                                null
                        ));
                    }

                    varargsEncontrado = true;
                }
            }
        }

        boolean mainEncontrado = false;

        for (JmmNode method : rootNode.getChildren("MethodDeclaration")) {
            String methodName = method.get("name");

            if (methodName.equals("main")) {
                if (method.get("isStatic").equals("true") && method.get("type").equals("void")) {
                    mainEncontrado = true;
                } else {
                    reports.add(Report.newError(
                            Stage.SEMANTIC,
                            method.getLine(),
                            method.getColumn(),
                            "Método 'main' deve ser 'public static void main(String[] args)'.",
                            null
                    ));
                }
            }
        }

        if (!mainEncontrado) {
            reports.add(Report.newError(
                    Stage.SEMANTIC,
                    -1,
                    -1,
                    "Método 'main' não foi encontrado ou está incorretamente definido.",
                    null
            ));
        }

        // Verificação de uso incorreto de 'this'
        for (JmmNode method : rootNode.getChildren("MethodDeclaration")) {
            for (JmmNode stmt : method.getChildren("Stmt")) {
                if (stmt.getKind().equals("ThisExpr") && method.get("isStatic").equals("true")) {
                    reports.add(Report.newError(
                            Stage.SEMANTIC,
                            stmt.getLine(),
                            stmt.getColumn(),
                            "'this' não pode ser usado em métodos estáticos.",
                            null
                    ));
                }
            }
        }

        // Verificação de retorno correto nos métodos
        for (JmmNode method : rootNode.getChildren("MethodDeclaration")) {
            JmmNode returnNode = method.getChildren("ReturnStmt").isEmpty()
                    ? null
                    : method.getChildren("ReturnStmt").get(0);

            String returnType = method.get("type");

            if (returnType.equals("int") && (returnNode == null || !returnNode.getKind().equals("IntegerLiteral"))) {
                reports.add(Report.newError(
                        Stage.SEMANTIC,
                        method.getLine(),
                        method.getColumn(),
                        "Método '" + method.get("name") + "' deve retornar um valor do tipo 'int'.",
                        null
                ));
            }

            if (returnType.equals("void") && returnNode != null) {
                reports.add(Report.newError(
                        Stage.SEMANTIC,
                        returnNode.getLine(),
                        returnNode.getColumn(),
                        "Método 'void' não pode conter uma instrução 'return' com valor.",
                        null
                ));
            }
        }

        // Verificação de chamadas corretas a 'io.println'
        for (JmmNode stmt : rootNode.getDescendants("PrintlnStmt")) {
            if (stmt.getChildren().isEmpty()) {
                reports.add(Report.newError(
                        Stage.SEMANTIC,
                        stmt.getLine(),
                        stmt.getColumn(),
                        "A chamada 'io.println' deve conter um argumento.",
                        null
                ));
            }
        }


        // This is a simple implementation that assumes all passes are implemented as visitors, each one making a full visit of the AST.
        // There are other implementations that reduce the number of full AST visits, this is not required for the work, but a nice challenge if you want to try.
        for (var analysisVisitor : analysisVisitors) {
            try {
                var passReports = analysisVisitor.analyze(rootNode, table);

                var hasSymbolTableErrors = passReports.stream()
                        .anyMatch(report -> report.getType() == ReportType.ERROR);


                reports.addAll(passReports);

                // Return early in case of error report
                if (hasSymbolTableErrors) {
                    System.out.println("Found errors: " + reports);
                    return new JmmSemanticsResult(semanticsResult, reports);
                }

            } catch (Exception e) {
                reports.add(Report.newError(Stage.SEMANTIC,
                        -1,
                        -1,
                        "Problem while executing analysis pass '" + analysisVisitor.getClass() + "'",
                        e)
                );
                System.out.println("Exception: " + reports);
            }

        }


        return new JmmSemanticsResult(semanticsResult, reports);
    }


}
