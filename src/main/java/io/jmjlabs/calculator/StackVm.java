package io.jmjlabs.calculator;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class StackVm {
    public enum OpCode {
        PUSH_CONST,
        LOAD_VAR,
        STORE_VAR,
        NEG,
        FACT,
        ADD,
        SUB,
        MUL,
        DIV,
        MOD,
        POW,
        CALL
    }

    public record Instruction(OpCode op, double numArg, String symArg, int arity) {
        @Override
        public String toString() {
            return switch (op) {
                case PUSH_CONST -> "PUSH_CONST " + Expr.formatNumber(numArg);
                case LOAD_VAR -> "LOAD_VAR   " + symArg;
                case STORE_VAR -> "STORE_VAR  " + symArg;
                case CALL -> "CALL       " + symArg + "/" + arity;
                default -> op.name();
            };
        }
    }

    private record UserFn(List<String> params, List<Instruction> compiledBody) {}

    private final Map<String, Double> vars = new LinkedHashMap<>();
    private final Map<String, UserFn> functions = new LinkedHashMap<>();
    private int callDepth;

    public StackVm() {
        vars.put("pi", Math.PI);
        vars.put("e", Math.E);
        vars.put("tau", Math.PI * 2.0);
        vars.put("phi", (1.0 + Math.sqrt(5.0)) / 2.0);
    }

    public record ExecutionReport(
            double finalResult,
            List<String> stepValues,
            List<Instruction> bytecode,
            Map<String, Double> variables
    ) {}

    public ExecutionReport evaluateProgram(List<Expr> statements, boolean foldConstants) {
        List<Instruction> allBytecode = new ArrayList<>();
        List<String> stepOutputs = new ArrayList<>();
        double lastVal = 0.0;

        for (Expr rawStmt : statements) {
            Expr stmt = foldConstants ? PrattParser.foldConstants(rawStmt) : rawStmt;
            if (stmt instanceof Expr.FnDef fnDef) {
                List<Instruction> fnCode = compileExpr(fnDef.body());
                functions.put(fnDef.name(), new UserFn(fnDef.params(), fnCode));
                stepOutputs.add("fn " + fnDef.name() + "(" + String.join(", ", fnDef.params()) + ") defined");
                continue;
            }
            List<Instruction> code = compileExpr(stmt);
            allBytecode.addAll(code);
            lastVal = executeBytecode(code, vars);
            if (stmt instanceof Expr.LetBinding lb) {
                stepOutputs.add(lb.name() + " = " + Expr.formatNumber(lastVal));
            } else {
                stepOutputs.add(Expr.formatNumber(lastVal));
            }
        }

        return new ExecutionReport(lastVal, stepOutputs, allBytecode, new LinkedHashMap<>(vars));
    }

    public static List<Instruction> compileExpr(Expr expr) {
        List<Instruction> out = new ArrayList<>();
        emit(expr, out);
        return out;
    }

    private static void emit(Expr e, List<Instruction> out) {
        if (e instanceof Expr.NumberLit n) {
            out.add(new Instruction(OpCode.PUSH_CONST, n.value(), null, 0));
        } else if (e instanceof Expr.VarRef v) {
            out.add(new Instruction(OpCode.LOAD_VAR, 0.0, v.name(), 0));
        } else if (e instanceof Expr.UnaryOp u) {
            emit(u.operand(), out);
            if ("-".equals(u.op())) {
                out.add(new Instruction(OpCode.NEG, 0.0, null, 0));
            }
        } else if (e instanceof Expr.PostfixOp p) {
            emit(p.operand(), out);
            if ("!".equals(p.op())) {
                out.add(new Instruction(OpCode.FACT, 0.0, null, 0));
            }
        } else if (e instanceof Expr.BinaryOp b) {
            emit(b.left(), out);
            emit(b.right(), out);
            OpCode op = switch (b.op()) {
                case "+" -> OpCode.ADD;
                case "-" -> OpCode.SUB;
                case "*" -> OpCode.MUL;
                case "/" -> OpCode.DIV;
                case "%" -> OpCode.MOD;
                case "^" -> OpCode.POW;
                default -> throw new CalcException("Unknown binary operator " + b.op());
            };
            out.add(new Instruction(op, 0.0, null, 0));
        } else if (e instanceof Expr.CallExpr c) {
            for (Expr arg : c.args()) {
                emit(arg, out);
            }
            out.add(new Instruction(OpCode.CALL, 0.0, c.name(), c.args().size()));
        } else if (e instanceof Expr.LetBinding lb) {
            emit(lb.valueExpr(), out);
            out.add(new Instruction(OpCode.STORE_VAR, 0.0, lb.name(), 0));
        } else {
            throw new CalcException("Cannot compile statement directly into expression bytecode");
        }
    }

    private double executeBytecode(List<Instruction> code, Map<String, Double> scope) {
        if (callDepth > 128) {
            throw new CalcException("Maximum function recursion depth (128) exceeded");
        }
        Deque<Double> stack = new ArrayDeque<>();
        for (Instruction ins : code) {
            switch (ins.op()) {
                case PUSH_CONST -> stack.push(ins.numArg());
                case LOAD_VAR -> {
                    Double val = scope.get(ins.symArg());
                    if (val == null) {
                        val = vars.get(ins.symArg());
                    }
                    if (val == null) {
                        throw new CalcException("Undefined variable '" + ins.symArg() + "'");
                    }
                    stack.push(val);
                }
                case STORE_VAR -> {
                    double v = stack.peek();
                    if (isConstant(ins.symArg())) {
                        throw new CalcException("Cannot overwrite mathematical constant '" + ins.symArg() + "'");
                    }
                    scope.put(ins.symArg(), v);
                }
                case NEG -> stack.push(-stack.pop());
                case FACT -> stack.push(factorial(stack.pop()));
                case ADD -> {
                    double r = stack.pop();
                    double l = stack.pop();
                    stack.push(applyBinary("+", l, r));
                }
                case SUB -> {
                    double r = stack.pop();
                    double l = stack.pop();
                    stack.push(applyBinary("-", l, r));
                }
                case MUL -> {
                    double r = stack.pop();
                    double l = stack.pop();
                    stack.push(applyBinary("*", l, r));
                }
                case DIV -> {
                    double r = stack.pop();
                    double l = stack.pop();
                    stack.push(applyBinary("/", l, r));
                }
                case MOD -> {
                    double r = stack.pop();
                    double l = stack.pop();
                    stack.push(applyBinary("%", l, r));
                }
                case POW -> {
                    double r = stack.pop();
                    double l = stack.pop();
                    stack.push(applyBinary("^", l, r));
                }
                case CALL -> {
                    double[] args = new double[ins.arity()];
                    for (int i = ins.arity() - 1; i >= 0; i--) {
                        args[i] = stack.pop();
                    }
                    stack.push(invokeFunction(ins.symArg(), args));
                }
            }
        }
        return stack.isEmpty() ? 0.0 : stack.pop();
    }

    private double invokeFunction(String name, double[] args) {
        UserFn uf = functions.get(name);
        if (uf != null) {
            if (args.length != uf.params().size()) {
                throw new CalcException("Function '" + name + "' expects " + uf.params().size() + " arg(s), got " + args.length);
            }
            Map<String, Double> localScope = new LinkedHashMap<>(vars);
            for (int i = 0; i < args.length; i++) {
                localScope.put(uf.params().get(i), args[i]);
            }
            callDepth++;
            try {
                return executeBytecode(uf.compiledBody(), localScope);
            } finally {
                callDepth--;
            }
        }

        return switch (name) {
            case "sin" -> {
                checkArity(name, args, 1);
                yield Math.sin(args[0]);
            }
            case "cos" -> {
                checkArity(name, args, 1);
                yield Math.cos(args[0]);
            }
            case "tan" -> {
                checkArity(name, args, 1);
                yield Math.tan(args[0]);
            }
            case "asin" -> {
                checkArity(name, args, 1);
                yield Math.asin(args[0]);
            }
            case "acos" -> {
                checkArity(name, args, 1);
                yield Math.acos(args[0]);
            }
            case "atan" -> {
                checkArity(name, args, 1);
                yield Math.atan(args[0]);
            }
            case "sqrt" -> {
                checkArity(name, args, 1);
                if (args[0] < 0) {
                    throw new CalcException("sqrt domain error for negative argument");
                }
                yield Math.sqrt(args[0]);
            }
            case "cbrt" -> {
                checkArity(name, args, 1);
                yield Math.cbrt(args[0]);
            }
            case "abs" -> {
                checkArity(name, args, 1);
                yield Math.abs(args[0]);
            }
            case "ln" -> {
                checkArity(name, args, 1);
                if (args[0] <= 0) {
                    throw new CalcException("ln domain error: argument must be positive");
                }
                yield Math.log(args[0]);
            }
            case "log10" -> {
                checkArity(name, args, 1);
                if (args[0] <= 0) {
                    throw new CalcException("log10 domain error: argument must be positive");
                }
                yield Math.log10(args[0]);
            }
            case "log2" -> {
                checkArity(name, args, 1);
                if (args[0] <= 0) {
                    throw new CalcException("log2 domain error: argument must be positive");
                }
                yield Math.log(args[0]) / Math.log(2.0);
            }
            case "exp" -> {
                checkArity(name, args, 1);
                yield Math.exp(args[0]);
            }
            case "floor" -> {
                checkArity(name, args, 1);
                yield Math.floor(args[0]);
            }
            case "ceil" -> {
                checkArity(name, args, 1);
                yield Math.ceil(args[0]);
            }
            case "round" -> {
                checkArity(name, args, 1);
                yield (double) Math.round(args[0]);
            }
            case "min" -> {
                if (args.length < 1) {
                    throw new CalcException("min requires at least 1 argument");
                }
                double m = args[0];
                for (int i = 1; i < args.length; i++) {
                    m = Math.min(m, args[i]);
                }
                yield m;
            }
            case "max" -> {
                if (args.length < 1) {
                    throw new CalcException("max requires at least 1 argument");
                }
                double m = args[0];
                for (int i = 1; i < args.length; i++) {
                    m = Math.max(m, args[i]);
                }
                yield m;
            }
            case "gcd" -> {
                checkArity(name, args, 2);
                yield (double) gcd(Math.round(args[0]), Math.round(args[1]));
            }
            case "lcm" -> {
                checkArity(name, args, 2);
                long a = Math.abs(Math.round(args[0]));
                long b = Math.abs(Math.round(args[1]));
                yield a == 0 || b == 0 ? 0.0 : (double) ((a / gcd(a, b)) * b);
            }
            default -> throw new CalcException("Unknown function '" + name + "'");
        };
    }

    public static double applyBinary(String op, double l, double r) {
        return switch (op) {
            case "+" -> l + r;
            case "-" -> l - r;
            case "*" -> l * r;
            case "/" -> {
                if (r == 0.0) {
                    throw new CalcException("Division by zero");
                }
                yield l / r;
            }
            case "%" -> {
                if (r == 0.0) {
                    throw new CalcException("Modulo by zero");
                }
                yield l % r;
            }
            case "^" -> Math.pow(l, r);
            default -> throw new CalcException("Unknown binary operator: " + op);
        };
    }

    public static double factorial(double val) {
        if (val < 0 || val != Math.rint(val) || val > 170) {
            throw new CalcException("Factorial requires an integer in [0..170]");
        }
        int n = (int) val;
        double acc = 1.0;
        for (int i = 2; i <= n; i++) {
            acc *= i;
        }
        return acc;
    }

    private static long gcd(long a, long b) {
        a = Math.abs(a);
        b = Math.abs(b);
        while (b != 0) {
            long t = a % b;
            a = b;
            b = t;
        }
        return a;
    }

    private static boolean isConstant(String sym) {
        return "pi".equals(sym) || "e".equals(sym) || "tau".equals(sym) || "phi".equals(sym);
    }

    private static void checkArity(String fn, double[] args, int want) {
        if (args.length != want) {
            throw new CalcException(fn + "() expects " + want + " argument(s), got " + args.length);
        }
    }
}
