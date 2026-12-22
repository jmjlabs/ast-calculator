package io.jmjlabs.calculator.demo;

import io.jmjlabs.calculator.CalcException;
import io.jmjlabs.calculator.Expr;
import io.jmjlabs.calculator.PrattParser;
import io.jmjlabs.calculator.StackVm;
import java.util.ArrayList;
import java.util.List;

public final class DemoEngine {

    public String dispatchJson(String requestJson) {
        String source = extractJsonString(requestJson, "source", "2 + 3 * 4");
        boolean fold = !"false".equalsIgnoreCase(extractJsonString(requestJson, "fold_constants", "true"));

        try {
            List<Expr> rawAst = PrattParser.parseProgram(source);
            List<Expr> foldedAst = new ArrayList<>(rawAst.size());
            for (Expr e : rawAst) {
                foldedAst.add(PrattParser.foldConstants(e));
            }

            StackVm vm = new StackVm();
            StackVm.ExecutionReport rep = vm.evaluateProgram(rawAst, fold);

            StringBuilder bcText = new StringBuilder();
            for (int i = 0; i < rep.bytecode().size(); i++) {
                bcText.append(pad3(i)).append("  ").append(rep.bytecode().get(i)).append('\n');
            }

            String finalStr = Expr.formatNumber(rep.finalResult());
            String stepsStr = String.join("\n", rep.stepValues());
            String treeStr = Expr.renderTree(fold ? foldedAst : rawAst);

            StringBuilder resp = new StringBuilder();
            resp.append("{\"ok\":true");
            resp.append(",\"result\":");
            appendJsonString(finalStr, resp);
            resp.append(",\"instruction_count\":").append(rep.bytecode().size());
            resp.append(",\"steps\":");
            appendJsonString(stepsStr, resp);
            resp.append(",\"ast_tree\":");
            appendJsonString(treeStr, resp);
            resp.append(",\"bytecode\":");
            appendJsonString(bcText.toString().trim(), resp);
            resp.append("}");
            return resp.toString();
        } catch (CalcException ex) {
            StringBuilder resp = new StringBuilder();
            resp.append("{\"ok\":false,\"error\":");
            appendJsonString(ex.getMessage(), resp);
            resp.append("}");
            return resp.toString();
        }
    }

    public static String runCliDemo() {
        String script = "fn hypot(a, b) = sqrt(a^2 + b^2);\n"
                + "let legA = 3 * (1 + 1);\n"
                + "let legB = 2^3;\n"
                + "hypot(legA, legB) + 5! / 120";

        List<Expr> ast = PrattParser.parseProgram(script);
        StackVm vm = new StackVm();
        StackVm.ExecutionReport rep = vm.evaluateProgram(ast, true);

        StringBuilder out = new StringBuilder();
        out.append("=== ast-calculator Pratt Expression Compiler, Constant Folder & Stack VM Demonstration ===\n\n");
        out.append("Program:\n").append(script).append("\n\n");
        out.append("--- 1. Pratt Operator-Precedence AST ---\n").append(Expr.renderTree(ast)).append("\n\n");
        out.append("--- 2. Compiled Stack-VM Bytecode (Constant-Folded) ---\n");
        for (int i = 0; i < rep.bytecode().size(); i++) {
            out.append("  ").append(pad3(i)).append("  ").append(rep.bytecode().get(i)).append('\n');
        }
        out.append("\n--- 3. Statement Outputs ---\n  ").append(String.join("\n  ", rep.stepValues())).append("\n");
        return out.toString();
    }

    private static String pad3(int n) {
        if (n < 10) {
            return "00" + n;
        }
        if (n < 100) {
            return "0" + n;
        }
        return Integer.toString(n);
    }

    private static String extractJsonString(String json, String key, String fallback) {
        if (json == null) {
            return fallback;
        }
        String needle = "\"" + key + "\"";
        int kPos = json.indexOf(needle);
        if (kPos < 0) {
            return fallback;
        }
        int colon = json.indexOf(':', kPos + needle.length());
        if (colon < 0) {
            return fallback;
        }
        int i = colon + 1;
        while (i < json.length() && Character.isWhitespace(json.charAt(i))) {
            i++;
        }
        if (i >= json.length() || json.charAt(i) != '"') {
            return fallback;
        }
        i++;
        StringBuilder sb = new StringBuilder();
        while (i < json.length()) {
            char c = json.charAt(i++);
            if (c == '"') {
                return sb.toString();
            }
            if (c == '\\' && i < json.length()) {
                char esc = json.charAt(i++);
                switch (esc) {
                    case 'n' -> sb.append('\n');
                    case 'r' -> sb.append('\r');
                    case 't' -> sb.append('\t');
                    case '"' -> sb.append('"');
                    case '\\' -> sb.append('\\');
                    default -> sb.append(esc);
                }
            } else {
                sb.append(c);
            }
        }
        return fallback;
    }

    private static void appendJsonString(String s, StringBuilder sb) {
        sb.append('"');
        if (s != null) {
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                switch (c) {
                    case '"' -> sb.append("\\\"");
                    case '\\' -> sb.append("\\\\");
                    case '\n' -> sb.append("\\n");
                    case '\r' -> sb.append("\\r");
                    case '\t' -> sb.append("\\t");
                    default -> sb.append(c);
                }
            }
        }
        sb.append('"');
    }
}
