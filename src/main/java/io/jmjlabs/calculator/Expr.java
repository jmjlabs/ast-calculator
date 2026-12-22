package io.jmjlabs.calculator;

import java.util.List;

public sealed interface Expr permits
        Expr.NumberLit,
        Expr.VarRef,
        Expr.UnaryOp,
        Expr.PostfixOp,
        Expr.BinaryOp,
        Expr.CallExpr,
        Expr.LetBinding,
        Expr.FnDef {

    record NumberLit(double value) implements Expr {}

    record VarRef(String name) implements Expr {}

    record UnaryOp(String op, Expr operand) implements Expr {}

    record PostfixOp(String op, Expr operand) implements Expr {}

    record BinaryOp(String op, Expr left, Expr right) implements Expr {}

    record CallExpr(String name, List<Expr> args) implements Expr {}

    record LetBinding(String name, Expr valueExpr) implements Expr {}

    record FnDef(String name, List<String> params, Expr body) implements Expr {}

    static String formatNumber(double v) {
        if (Double.isNaN(v) || Double.isInfinite(v)) {
            return Double.toString(v);
        }
        if (v == 0.0) {
            return "0";
        }
        long asLong = (long) v;
        if ((double) asLong == v && Math.abs(v) < 9e15) {
            return Long.toString(asLong);
        }
        // Trim IEEE-754 representation artifacts cleanly
        String s = Double.toString(Math.round(v * 1e12) / 1e12);
        if (s.endsWith(".0")) {
            return s.substring(0, s.length() - 2);
        }
        return s;
    }

    static String renderTree(List<Expr> statements) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < statements.size(); i++) {
            renderOne(statements.get(i), "", i == statements.size() - 1, sb);
        }
        return sb.toString().trim();
    }

    private static void renderOne(Expr e, String prefix, boolean isLast, StringBuilder sb) {
        String conn = prefix.isEmpty() ? "" : (isLast ? "└── " : "├── ");
        String child = prefix + (prefix.isEmpty() ? "" : (isLast ? "    " : "│   "));

        if (e instanceof NumberLit n) {
            sb.append(prefix).append(conn).append("Number(").append(formatNumber(n.value())).append(")\n");
        } else if (e instanceof VarRef v) {
            sb.append(prefix).append(conn).append("Var(").append(v.name()).append(")\n");
        } else if (e instanceof UnaryOp u) {
            sb.append(prefix).append(conn).append("Prefix(").append(u.op()).append(")\n");
            renderOne(u.operand(), child, true, sb);
        } else if (e instanceof PostfixOp p) {
            sb.append(prefix).append(conn).append("Postfix(").append(p.op()).append(")\n");
            renderOne(p.operand(), child, true, sb);
        } else if (e instanceof BinaryOp b) {
            sb.append(prefix).append(conn).append("Binary(").append(b.op()).append(")\n");
            renderOne(b.left(), child, false, sb);
            renderOne(b.right(), child, true, sb);
        } else if (e instanceof CallExpr c) {
            sb.append(prefix).append(conn).append("Call(").append(c.name()).append("/").append(c.args().size()).append(")\n");
            for (int i = 0; i < c.args().size(); i++) {
                renderOne(c.args().get(i), child, i == c.args().size() - 1, sb);
            }
        } else if (e instanceof LetBinding lb) {
            sb.append(prefix).append(conn).append("Let(").append(lb.name()).append(" =)\n");
            renderOne(lb.valueExpr(), child, true, sb);
        } else if (e instanceof FnDef fd) {
            sb.append(prefix).append(conn).append("FnDef(").append(fd.name()).append("(")
                    .append(String.join(", ", fd.params())).append("))\n");
            renderOne(fd.body(), child, true, sb);
        }
    }
}
