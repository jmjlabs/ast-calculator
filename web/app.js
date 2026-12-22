(function () {
  const badge = document.getElementById("wasmStatus");
  const term = document.getElementById("terminalOut");
  const resBadge = document.getElementById("resBadge");
  const foldEl = document.getElementById("foldOpt");
  const viewEl = document.getElementById("viewMode");
  const exprEl = document.getElementById("exprInput");

  const presets = {
    fn: {
      fold: "false",
      src: "fn hypot(a, b) = sqrt(a^2 + b^2)\nlet legA = 3(1 + 1)\nlet legB = 2^3\nhypot(legA, legB) + 5! / 24"
    },
    prec: {
      fold: "false",
      src: "# Right-associative power & unary minus:\n2^3^2\n-2^2\n(-2)^2"
    },
    fold: {
      fold: "true",
      src: "# Toggle Constant Folding above to watch 9 instructions collapse into 1!\n2 + 3 * 4^2 + 5!"
    },
    trig: {
      fold: "false",
      src: "sin(pi / 2) + cos(2pi) + log2(1024) + gcd(144, 60)"
    }
  };

  document.querySelectorAll("[data-preset]").forEach((btn) => {
    btn.addEventListener("click", () => {
      const p = presets[btn.dataset.preset];
      if (!p) return;
      foldEl.value = p.fold;
      exprEl.value = p.src;
      evaluate();
    });
  });

  foldEl.addEventListener("change", evaluate);
  viewEl.addEventListener("change", evaluate);
  document.getElementById("evalBtn").addEventListener("click", evaluate);

  function evaluate() {
    if (typeof window.jmjDemoDispatch !== "function") return;
    const res = JSON.parse(window.jmjDemoDispatch(JSON.stringify({
      source: exprEl.value,
      fold_constants: foldEl.value
    })));

    if (!res.ok) {
      resBadge.textContent = "Compile / Runtime Error";
      term.textContent = "CalcException:\n  " + res.error;
      document.getElementById("mResult").textContent = "ERR";
      document.getElementById("mIns").textContent = "0";
      return;
    }

    resBadge.textContent = "= " + res.result;
    document.getElementById("mResult").textContent = res.result;
    document.getElementById("mIns").textContent = res.instruction_count;

    if (viewEl.value === "ast") {
      term.textContent = "--- Pratt AST ---\n" + res.ast_tree;
    } else if (viewEl.value === "bc") {
      term.textContent = "--- Stack-VM Bytecode ---\n" + res.bytecode;
    } else {
      term.textContent =
        "--- Statement Evaluations ---\n" + res.steps +
        "\n\n--- Pratt AST ---\n" + res.ast_tree +
        "\n\n--- Stack-VM Bytecode ---\n" + res.bytecode;
    }
  }

  try {
    if (typeof main === "function") {
      main([]);
    }
    badge.textContent = "TeaVM Java AOT Active";
    badge.classList.add("ready");
    evaluate();
  } catch (err) {
    badge.textContent = "TeaVM Boot Error";
    term.textContent = "Failed to initialize teavm.js: " + err.message;
  }
})();
