package io.jmjlabs.calculator;

import java.util.ArrayList;
import java.util.List;

public final class PrattParser {
    private enum TKind {
        NUM, IDENT, PLUS, MINUS, STAR, SLASH, PERCENT, CARET, BANG,
        LPAREN, RPAREN, COMMA, EQ, SEMI, EOF
    }

    private record Tok(TKind kind, String text, int pos) {}

    private final List<Tok> tokens;
    private int cur;

    private PrattParser(List<Tok> tokens) {
        this.tokens = tokens;
    }

    public static List<Expr> parseProgram(String source) {
        if (source == null || source.trim().isEmpty()) {
            throw new CalcException("Expression input cannot be empty");
        }
        List<Tok> lexed = lex(source);
        PrattParser parser = new PrattParser(lexed);
        List<Expr> stmts = new ArrayList<>();
        while (parser.peek().kind() != TKind.EOF) {
            if (parser.peek().kind() == TKind.SEMI) {
                parser.advance();
                continue;
            }
            stmts.add(parser.parseStatement());
            if (parser.peek().kind() == TKind.SEMI) {
                parser.advance();
            } else if (parser.peek().kind() != TKind.EOF) {
                throw new CalcException("Unexpected token '" + parser.peek().text() + "' at offset " + parser.peek().pos());
            }
        }
        if (stmts.isEmpty()) {
            throw new CalcException("No expressions found");
        }
        return stmts;
    }

    private Expr parseStatement() {
        if (peek().kind() == TKind.IDENT && "let".equals(peek().text())) {
            advance();
            Tok name = expect(TKind.IDENT, "variable identifier");
            expect(TKind.EQ, "'='");
            return new Expr.LetBinding(name.text(), parseExpression(0));
        }
        if (peek().kind() == TKind.IDENT && "fn".equals(peek().text())) {
            advance();
            Tok fnName = expect(TKind.IDENT, "function name");
            expect(TKind.LPAREN, "'('");
            List<String> params = new ArrayList<>();
            if (peek().kind() != TKind.RPAREN) {
                params.add(expect(TKind.IDENT, "parameter name").text());
                while (peek().kind() == TKind.COMMA) {
                    advance();
                    params.add(expect(TKind.IDENT, "parameter name").text());
                }
            }
            expect(TKind.RPAREN, "')'");
            expect(TKind.EQ, "'='");
            return new Expr.FnDef(fnName.text(), params, parseExpression(0));
        }
        // Shorthand assignment: x = expr
        if (peek().kind() == TKind.IDENT && lookahead(1).kind() == TKind.EQ) {
            String name = advance().text();
            advance(); // '='
            return new Expr.LetBinding(name, parseExpression(0));
        }
        return parseExpression(0);
    }

    // Pratt Top-Down Operator Precedence (binding powers):
    // + / - (infix): lbp=10, rbp=11
    // * / / / % (infix) & implicit multiplication: lbp=20, rbp=21
    // unary prefix + / -: rbp=30 (NOTE: lower than '^' so -2^2 == -(2^2) == -4 per math convention!)
    // ^ (right-associative power): lbp=40, rbp=39
    // ! (postfix factorial): lbp=50
    private Expr parseExpression(int minBp) {
        Expr lhs = parsePrefix();

        while (true) {
            Tok op = peek();

            // Postfix factorial '!'
            if (op.kind() == TKind.BANG) {
                if (50 < minBp) {
                    break;
                }
                advance();
                lhs = new Expr.PostfixOp("!", lhs);
                continue;
            }

            // Implicit juxtapositional multiplication: e.g. 2pi, 3(x + 1), (a + b)(c + d)
            if (canImplicitMultiply(lhs, op)) {
                if (20 < minBp) {
                    break;
                }
                Expr rhs = parseExpression(21);
                lhs = new Expr.BinaryOp("*", lhs, rhs);
                continue;
            }

            int[] bp = infixBindingPower(op.kind());
            if (bp == null || bp[0] < minBp) {
                break;
            }
            advance();
            Expr rhs = parseExpression(bp[1]);
            lhs = new Expr.BinaryOp(op.text(), lhs, rhs);
        }

        return lhs;
    }

    private Expr parsePrefix() {
        Tok t = peek();
        return switch (t.kind()) {
            case NUM -> {
                advance();
                yield new Expr.NumberLit(Double.parseDouble(t.text()));
            }
            case PLUS -> {
                advance();
                yield new Expr.UnaryOp("+", parseExpression(30));
            }
            case MINUS -> {
                advance();
                yield new Expr.UnaryOp("-", parseExpression(30));
            }
            case LPAREN -> {
                advance();
                Expr inner = parseExpression(0);
                expect(TKind.RPAREN, "')'");
                yield inner;
            }
            case IDENT -> {
                advance();
                if (peek().kind() == TKind.LPAREN) {
                    advance();
                    List<Expr> args = new ArrayList<>();
                    if (peek().kind() != TKind.RPAREN) {
                        args.add(parseExpression(0));
                        while (peek().kind() == TKind.COMMA) {
                            advance();
                            args.add(parseExpression(0));
                        }
                    }
                    expect(TKind.RPAREN, "')'");
                    yield new Expr.CallExpr(t.text(), args);
                }
                yield new Expr.VarRef(t.text());
            }
            default -> throw new CalcException("Expected expression operand but found '" + t.text() + "' at offset " + t.pos());
        };
    }

    private static boolean canImplicitMultiply(Expr lhs, Tok next) {
        // Trigger implicit '*' when a numeric literal or parenthesized/postfix term is immediately followed by '(' or IDENT
        if (next.kind() == TKind.LPAREN) {
            return !(lhs instanceof Expr.VarRef);
        }
        if (next.kind() == TKind.IDENT) {
            return lhs instanceof Expr.NumberLit || lhs instanceof Expr.PostfixOp;
        }
        return false;
    }

    private static int[] infixBindingPower(TKind kind) {
        return switch (kind) {
            case PLUS, MINUS -> new int[]{10, 11};
            case STAR, SLASH, PERCENT -> new int[]{20, 21};
            case CARET -> new int[]{40, 39}; // Right-associative: 2^3^2 == 2^(3^2) == 512
            default -> null;
        };
    }

    public static Expr foldConstants(Expr expr) {
        if (expr instanceof Expr.UnaryOp u) {
            Expr inner = foldConstants(u.operand());
            if (inner instanceof Expr.NumberLit n) {
                return new Expr.NumberLit("-".equals(u.op()) ? -n.value() : n.value());
            }
            return new Expr.UnaryOp(u.op(), inner);
        }
        if (expr instanceof Expr.PostfixOp p) {
            Expr inner = foldConstants(p.operand());
            if (inner instanceof Expr.NumberLit n && "!".equals(p.op())) {
                return new Expr.NumberLit(StackVm.factorial(n.value()));
            }
            return new Expr.PostfixOp(p.op(), inner);
        }
        if (expr instanceof Expr.BinaryOp b) {
            Expr l = foldConstants(b.left());
            Expr r = foldConstants(b.right());
            if (l instanceof Expr.NumberLit nl && r instanceof Expr.NumberLit nr) {
                return new Expr.NumberLit(StackVm.applyBinary(b.op(), nl.value(), nr.value()));
            }
            return new Expr.BinaryOp(b.op(), l, r);
        }
        if (expr instanceof Expr.CallExpr c) {
            List<Expr> foldedArgs = new ArrayList<>(c.args().size());
            for (Expr a : c.args()) {
                foldedArgs.add(foldConstants(a));
            }
            return new Expr.CallExpr(c.name(), foldedArgs);
        }
        if (expr instanceof Expr.LetBinding lb) {
            return new Expr.LetBinding(lb.name(), foldConstants(lb.valueExpr()));
        }
        if (expr instanceof Expr.FnDef fd) {
            return new Expr.FnDef(fd.name(), fd.params(), foldConstants(fd.body()));
        }
        return expr;
    }

    private Tok expect(TKind kind, String expected) {
        Tok t = peek();
        if (t.kind() != kind) {
            throw new CalcException("Expected " + expected + " at offset " + t.pos() + ", found '" + t.text() + "'");
        }
        return advance();
    }

    private Tok peek() {
        return tokens.get(cur);
    }

    private Tok lookahead(int delta) {
        int idx = Math.min(tokens.size() - 1, cur + delta);
        return tokens.get(idx);
    }

    private Tok advance() {
        Tok t = tokens.get(cur);
        if (cur < tokens.size() - 1) {
            cur++;
        }
        return t;
    }

    private static List<Tok> lex(String s) {
        List<Tok> out = new ArrayList<>();
        int i = 0;
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c == ' ' || c == '\t' || c == '\r') {
                i++;
                continue;
            }
            if (c == '#') {
                while (i < s.length() && s.charAt(i) != '\n') {
                    i++;
                }
                continue;
            }
            if (c == '\n' || c == ';') {
                out.add(new Tok(TKind.SEMI, ";", i));
                i++;
                continue;
            }
            int pos = i;
            switch (c) {
                case '+' -> {
                    out.add(new Tok(TKind.PLUS, "+", pos));
                    i++;
                }
                case '-' -> {
                    out.add(new Tok(TKind.MINUS, "-", pos));
                    i++;
                }
                case '*' -> {
                    if (i + 1 < s.length() && s.charAt(i + 1) == '*') {
                        out.add(new Tok(TKind.CARET, "^", pos));
                        i += 2;
                    } else {
                        out.add(new Tok(TKind.STAR, "*", pos));
                        i++;
                    }
                }
                case '/' -> {
                    out.add(new Tok(TKind.SLASH, "/", pos));
                    i++;
                }
                case '%' -> {
                    out.add(new Tok(TKind.PERCENT, "%", pos));
                    i++;
                }
                case '^' -> {
                    out.add(new Tok(TKind.CARET, "^", pos));
                    i++;
                }
                case '!' -> {
                    out.add(new Tok(TKind.BANG, "!", pos));
                    i++;
                }
                case '(' -> {
                    out.add(new Tok(TKind.LPAREN, "(", pos));
                    i++;
                }
                case ')' -> {
                    out.add(new Tok(TKind.RPAREN, ")", pos));
                    i++;
                }
                case ',' -> {
                    out.add(new Tok(TKind.COMMA, ",", pos));
                    i++;
                }
                case '=' -> {
                    out.add(new Tok(TKind.EQ, "=", pos));
                    i++;
                }
                default -> {
                    if ((c >= '0' && c <= '9') || (c == '.' && i + 1 < s.length() && Character.isDigit(s.charAt(i + 1)))) {
                        int start = i;
                        boolean sawDot = false;
                        while (i < s.length()) {
                            char nc = s.charAt(i);
                            if (nc >= '0' && nc <= '9') {
                                i++;
                            } else if (nc == '.' && !sawDot) {
                                sawDot = true;
                                i++;
                            } else if ((nc == 'e' || nc == 'E') && i > start) {
                                i++;
                                if (i < s.length() && (s.charAt(i) == '+' || s.charAt(i) == '-')) {
                                    i++;
                                }
                            } else {
                                break;
                            }
                        }
                        out.add(new Tok(TKind.NUM, s.substring(start, i), pos));
                    } else if (Character.isLetter(c) || c == '_') {
                        int start = i;
                        while (i < s.length() && (Character.isLetterOrDigit(s.charAt(i)) || s.charAt(i) == '_')) {
                            i++;
                        }
                        out.add(new Tok(TKind.IDENT, s.substring(start, i), pos));
                    } else {
                        throw new CalcException("Unexpected character '" + c + "' at offset " + pos);
                    }
                }
            }
        }
        out.add(new Tok(TKind.EOF, "", s.length()));
        return out;
    }
}
