package pt.up.fe.comp2025.optimization;

/**
 * Represents the result of generating OLLIR code for an expression.
 * Contains both the computational part (setup instructions) and the actual expression code.
 */
public class OllirExprResult {
    private final String computation;
    private final String code;

    public static final OllirExprResult EMPTY = new OllirExprResult("", "");

    public OllirExprResult(String computation, String code) {
        this.computation = computation;
        this.code = code;
    }

    /**
     * Returns the computation part, which contains any setup instructions
     * needed before the actual expression can be evaluated.
     */
    public String getComputation() {
        return computation;
    }

    /**
     * Returns the code for the expression itself, which can be used
     * in other expressions or as the right-hand side of an assignment.
     */
    public String getCode() {
        return code;
    }
}