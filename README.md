# ast-calculator

Top-down Pratt operator-precedence mathematical expression compiler, AST constant folder, user-defined function/variable environment, and stack-bytecode virtual machine in Java 25 LTS with a TeaVM AOT browser playground.

## System Intention & Functional Specification

`ast-calculator` compiles algebraic scripts into a sealed Java AST using Vaughan Pratt's binding-power algorithm, optimizes pure subtrees via constant folding, and lowers expressions into linear stack-machine bytecode:

- **Mathematical Pratt Precedence & Implicit Juxtaposition:** Accurately binds postfix factorial (`!`, `lbp=50`) above right-associative exponentiation (`^` / `**`, `lbp=40, rbp=39`), prefix unary negation (`-`, `rbp=30`, so `-2^2 == -4` while `(-2)^2 == 4`), implicit multiplication (`2pi`, `3(x + 1)`), multiplicative (`*`, `/`, `%`, `lbp=20`), and additive (`+`, `-`, `lbp=10`) tiers.
- **Variables, User Functions & Scientific Intrinsics:** Supports `let x = expr`, user-defined functions (`fn hypot(a, b) = sqrt(a^2 + b^2)`), protected constants (`pi`, `e`, `tau`, `phi`), and 20 scientific builtins (`sin`, `cos`, `tan`, `asin`, `acos`, `atan`, `sqrt`, `cbrt`, `abs`, `ln`, `log10`, `log2`, `exp`, `floor`, `ceil`, `round`, `min`, `max`, `gcd`, `lcm`).
- **Compile-Time Constant Folding & Stack-VM Disassembly:** Collapses constant arithmetic subtrees at compile time (toggleable via `--no-fold`) before emitting 12-opcode stack instructions (`PUSH_CONST`, `LOAD_VAR`, `STORE_VAR`, `ADD`..`POW`, `NEG`, `FACT`, `CALL`).

## Architecture & Data Flow

```text
  Math Script (fn / let / expressions)
                   |
                   v
 +----------------------------------------------------------+
 |                      ast-calculator                      |
 |                                                          |
 |  +----------------------+    +------------------------+  |
 |  | PrattParser          |--->| PrattParser.foldConst  |  |
 |  | (lbp/rbp Precedence  |    | (Compile-Time Folding) |  |
 |  |  & Implicit Multiply)|    +-----------+------------+  |
 |  +----------------------+                |               |
 |                                          v               |
 |                              +------------------------+  |
 |                              | StackVm Bytecode & Run |  |
 |                              | - 12 Stack OpCodes     |  |
 |                              | - Lexical Fn Scopes    |  |
 |                              +------------------------+  |
 +----------------------------------------------------------+
```

## Module Responsibilities

| Module / File | Responsibility |
| :--- | :--- |
| `CalcException.java` | Domain, syntax, arity, and recursion-limit diagnostic exception. |
| `Expr.java` | Sealed expression/statement AST (`NumberLit`, `VarRef`, `UnaryOp`, `PostfixOp`, `BinaryOp`, `CallExpr`, `LetBinding`, `FnDef`) and tree renderer. |
| `PrattParser.java` | Tokenizer, Pratt `(lbp, rbp)` recursive precedence parser, implicit multiplication detector, and constant-folding optimizer. |
| `StackVm.java` | AST-to-bytecode compiler, `ArrayDeque` operand-stack VM, scientific intrinsics, and bounded recursion frame executor. |
| `demo/DemoEngine.java` | Pure-Java AST, folding, and bytecode disassembly service shared by `--demo` and TeaVM. |
| `src/teavm/java/.../WebBridge.java` | TeaVM `@JSFunctor` bridge exporting `window.jmjDemoDispatch`. |
| `cli/Main.java` | CLI entrypoint supporting `-e`, `--ast`, `--bytecode`, `--no-fold`, `--demo`, and interactive stdin REPL mode. |

## Design Decisions & Trade-offs

- **Pratt Binding Powers vs. Multi-Method Grammar Cascades:** Classic recursive-descent expression parsers require a separate method per precedence tier (`parseAdd -> parseMul -> parseUnary -> parsePow -> parsePostfix`). Pratt parsing encodes left and right binding powers in data (`^` uses `(40, 39)` for right-associativity; `+` uses `(10, 11)` for left-associativity) and handles prefix unary `-` (`rbp=30 < 40`) so `-2^2` naturally parses as `-(2^2)` without grammar hacks.
- **Bytecode Lowering Over Direct AST Tree-Walking:** Compiling `fn` bodies once into flat `List<Instruction>` arrays avoids re-traversing boxed AST nodes on repeated function calls and makes constant-folding savings directly observable in instruction counts.

## Time & Space Complexity

*Note: Complexity assumes an expression of $T$ tokens producing $N$ AST nodes and $I \le N$ bytecode instructions.*

| Operation | Time Complexity | Space Complexity |
| :--- | :--- | :--- |
| Lexical Scan & Pratt Parse | $O(T)$ | $O(N)$ AST + $O(D)$ parse stack |
| Constant-Folding Optimization Pass | $O(N)$ single bottom-up pass | $O(N)$ folded AST |
| Bytecode Compilation & Execution | $O(I)$ per evaluation | $O(I + S)$ instructions + operand stack depth $S$ |

## Edge Cases Handled

- **Unary Minus vs. Exponentiation Precedence:** Evaluates `-2^2 = -4` and `2^-3 = 0.125` accurately while respecting explicit parentheses `(-2)^2 = 4`.
- **Right-Associative Power Chains:** Evaluates `2^3^2 = 512` (`2^(3^2)`) rather than left-associative `64`.
- **Domain & Overflow Guards:** Rejects division/modulo by zero, negative `sqrt`, non-positive `ln`/`log`, non-integer or `> 170!` factorials, constant reassignment (`let pi = 3`), and recursion deeper than 128 frames.

## Usage & Verification Commands

```bash
# Compile with warnings-as-errors, run JUnit 5 suite, and build executable JAR
make lint
make test
make build

# Run self-contained CLI Pratt AST & bytecode disassembly walkthrough
make demo

# Build static GitHub Pages TeaVM playground (./dist)
make build-pages

# Evaluate an expression with AST and stack-VM bytecode inspection
java -jar target/ast-calculator.jar --ast --bytecode -e "fn f(x) = 2x^2 + 1; f(5)"
```

## Key Engineering Learnings

- **Implicit Multiplication Disambiguation:** Juxtaposition `f(x)` after a variable/function identifier `VarRef("f")` is a function call, whereas `3(x)` after `NumberLit(3)` or `5!(x)` after `PostfixOp("!")` is implicit multiplication; checking LHS AST node kind cleanly disambiguates the two without lexer hacks.
- **Asymmetric `(lbp, rbp)` Pairs:** Setting `rbp = lbp + 1` yields left-associativity (`10 - 3 - 2 == (10 - 3) - 2 == 5`), whereas `rbp = lbp - 1` yields right-associativity (`2 ^ 3 ^ 2 == 2 ^ (3 ^ 2) == 512`) in a single line of binding-power arithmetic.
