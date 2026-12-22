package io.jmjlabs.calculator.cli;

import io.jmjlabs.calculator.CalcException;
import io.jmjlabs.calculator.Expr;
import io.jmjlabs.calculator.PrattParser;
import io.jmjlabs.calculator.StackVm;
import io.jmjlabs.calculator.demo.DemoEngine;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;

public final class Main {
    private Main() {}

    public static void main(String[] args) {
        boolean showAst = false;
        boolean showBytecode = false;
        boolean fold = true;
        String inlineExpr = null;

        for (int i = 0; i < args.length; i++) {
            String a = args[i];
            switch (a) {
                case "--demo", "-demo" -> {
                    System.out.print(DemoEngine.runCliDemo());
                    return;
                }
                case "--ast" -> showAst = true;
                case "--bytecode" -> showBytecode = true;
                case "--no-fold" -> fold = false;
                case "-e", "--eval" -> {
                    if (i + 1 >= args.length) {
                        System.err.println("ast-calculator: missing expression for -e");
                        System.exit(2);
                    }
                    inlineExpr = args[++i];
                }
                default -> {
                    if (a.startsWith("-")) {
                        System.err.println("ast-calculator: unknown option " + a);
                        System.exit(2);
                    }
                    inlineExpr = a;
                }
            }
        }

        StackVm vm = new StackVm();
        if (inlineExpr != null) {
            runSnippet(vm, inlineExpr, fold, showAst, showBytecode, true);
            return;
        }

        try (BufferedReader br = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                if (line.trim().isEmpty()) {
                    continue;
                }
                runSnippet(vm, line, fold, showAst, showBytecode, false);
            }
        } catch (IOException ex) {
            System.err.println("I/O error: " + ex.getMessage());
            System.exit(2);
        }
    }

    private static void runSnippet(
            StackVm vm,
            String src,
            boolean fold,
            boolean showAst,
            boolean showBytecode,
            boolean exitOnErr
    ) {
        try {
            List<Expr> ast = PrattParser.parseProgram(src);
            if (showAst) {
                System.out.println(Expr.renderTree(ast));
            }
            StackVm.ExecutionReport rep = vm.evaluateProgram(ast, fold);
            if (showBytecode) {
                for (int i = 0; i < rep.bytecode().size(); i++) {
                    System.out.printf("%03d  %s%n", i, rep.bytecode().get(i));
                }
            }
            for (String s : rep.stepValues()) {
                System.out.println(s);
            }
        } catch (CalcException ex) {
            System.err.println("Error: " + ex.getMessage());
            if (exitOnErr) {
                System.exit(1);
            }
        }
    }
}
