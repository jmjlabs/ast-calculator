package io.jmjlabs.calculator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.jmjlabs.calculator.demo.DemoEngine;
import java.util.List;
import org.junit.jupiter.api.Test;

class CalculatorTest {

    private static double eval(String program) {
        List<Expr> ast = PrattParser.parseProgram(program);
        return new StackVm().evaluateProgram(ast, true).finalResult();
    }

    @Test
    void enforcesPrattPrecedenceRightAssociativePowerAndUnaryMinusPrecedence() {
        // Right-associative power: 2^3^2 == 2^(3^2) == 2^9 == 512 (not (2^3)^2 == 64)
        assertEquals(512.0, eval("2^3^2"), 1e-9);
        // Standard mathematical unary minus precedence: -2^2 == -(2^2) == -4
        assertEquals(-4.0, eval("-2^2"), 1e-9);
        assertEquals(4.0, eval("(-2)^2"), 1e-9);
        // Postfix factorial binds tighter than power and multiplication: 2 * 3! == 12
        assertEquals(12.0, eval("2 * 3!"), 1e-9);
        // Implicit multiplication: 2pi and 3(4 + 1)
        assertEquals(2.0 * Math.PI, eval("2pi"), 1e-9);
        assertEquals(15.0, eval("3(4 + 1)"), 1e-9);
    }

    @Test
    void evaluatesVariablesUserFunctionsAndConstantFolding() {
        String script = "fn quad(a, b, c, x) = a*x^2 + b*x + c;\n"
                + "let x0 = 5;\n"
                + "quad(2, 3, -10, x0) + gcd(48, 18)";
        // 2*25 + 15 - 10 + 6 = 61
        assertEquals(61.0, eval(script), 1e-9);

        // Constant folding collapses 2 + 3 * 4^2 into a single PUSH_CONST 50 instruction!
        List<Expr> raw = PrattParser.parseProgram("2 + 3 * 4^2");
        StackVm.ExecutionReport foldedRep = new StackVm().evaluateProgram(raw, true);
        assertEquals(1, foldedRep.bytecode().size());
        assertEquals(50.0, foldedRep.finalResult(), 1e-9);
    }

    @Test
    void guardsDivisionByZeroDomainErrorsAndConstantMutation() {
        assertThrows(CalcException.class, () -> eval("10 / (5 - 5)"));
        assertThrows(CalcException.class, () -> eval("sqrt(-1)"));
        assertThrows(CalcException.class, () -> eval("(-3)!"));
        assertThrows(CalcException.class, () -> eval("let pi = 3"));
    }

    @Test
    void demoEngineProducesBytecodeAndAstJson() {
        DemoEngine eng = new DemoEngine();
        String json = eng.dispatchJson("{\"source\":\"3! + 2^4\",\"fold_constants\":\"false\"}");
        assertTrue(json.contains("\"ok\":true"));
        assertTrue(json.contains("\"result\":\"22\""));
        assertTrue(DemoEngine.runCliDemo().contains("PUSH_CONST"));
    }
}
