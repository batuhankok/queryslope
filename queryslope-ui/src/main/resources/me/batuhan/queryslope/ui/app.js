(function () {
  const RESULTS = {
    violated: "Limit violated",
    failed: "Test failed",
    aborted: "Aborted",
    passed: "Passed",
  };
  const CHANGES = {
    REGRESSED: "Regressed",
    INCONCLUSIVE: "Inconclusive",
    IMPROVED: "Improved",
    ADDED: "Added",
    UNCHANGED: "Unchanged",
  };
  const VERDICTS = {
    PASS: "no regressions",
    REGRESSION: "regressions detected",
    INCONCLUSIVE: "inconclusive",
  };
  const THEME_ICON =
    "M12 3a9 9 0 1 0 0 18zM12 3a9 9 0 0 1 0 18";

  const app = document.getElementById("app");
  const filter = { text: "", result: "" };
  let data;

  /** Replaces characters that are invisible or change the direction of the surrounding text. */
  function visible(text) {
    return text.replace(/[\u0000-\u0008\u200e\u200f\u202a-\u202e\u2066-\u2069]/g, "\ufffd");
  }

  /** Creates an element. Text is always inserted as text, never as markup. */
  function el(name, attributes, ...children) {
    const element = document.createElement(name);
    for (const [key, value] of Object.entries(attributes || {})) {
      if (key.startsWith("on")) {
        element.addEventListener(key.slice(2), value);
      } else if (value !== undefined && value !== false) {
        element.setAttribute(key, value === true ? "" : value);
      }
    }
    element.append(...children.flat(Infinity)
      .filter((child) => child !== null && child !== undefined)
      .map((child) => child instanceof Node ? child : visible(String(child))));
    return element;
  }

  function icon(path) {
    const namespace = "http://www.w3.org/2000/svg";
    const svg = document.createElementNS(namespace, "svg");
    svg.setAttribute("viewBox", "0 0 24 24");
    svg.setAttribute("aria-hidden", "true");
    const shape = document.createElementNS(namespace, "path");
    shape.setAttribute("d", path);
    svg.append(shape);
    return svg;
  }

  function keyOf(test) {
    return test.module ? test.module + ":" + test.id : test.id;
  }

  function nameOf(id) {
    const signature = id.replace(/\(.*\)/, "");
    const hash = signature.indexOf("#");
    return hash < 0 ? signature : signature.slice(signature.lastIndexOf(".", hash) + 1);
  }

  function resultOf(test) {
    if (test.outcome === "FAILED") {
      return "failed";
    }
    if (test.outcome === "ABORTED") {
      return "aborted";
    }
    return test.violations.length > 0 ? "violated" : "passed";
  }

  function badge(kind, label) {
    return el("span", { class: "badge badge-" + kind.toLowerCase() }, label);
  }

  function plural(count, singular, pluralForm) {
    return count + " " + (count === 1 ? singular : pluralForm);
  }

  /** Distinguishes a measured zero, a lower bound and a missing measurement. */
  function queryCount(sample) {
    if (sample.status !== "MEASURED") {
      return "not measured";
    }
    return (sample.complete ? "" : "at least ") + sample.executions;
  }

  function milliseconds(micros) {
    return micros === undefined ? "unknown" : (micros / 1000).toFixed(1) + " ms";
  }

  function table(caption, headers, rows) {
    return el(
      "div",
      { class: "scroll", tabindex: "0", role: "region", "aria-label": caption },
      el(
        "table",
        {},
        el("caption", {}, caption),
        el(
          "thead",
          {},
          el("tr", {}, headers.map((header) =>
            el("th", { scope: "col", class: header.numeric ? "number" : undefined }, header.label)))
        ),
        el("tbody", {}, rows)
      )
    );
  }

  const text = (label) => ({ label });
  const number = (label) => ({ label, numeric: true });

  function section(title, ...content) {
    return el("section", {}, el("h2", {}, title), ...content);
  }

  function stat(value, label, kind) {
    return el("div", { class: "stat" + (kind && value > 0 ? " stat-" + kind : "") },
      el("dd", {}, value.toLocaleString("en")), el("dt", {}, label));
  }

  function overview() {
    const tests = data.report.tests;
    const count = (result) => tests.filter((test) => resultOf(test) === result).length;
    const nPlusOne = tests.reduce(
      (sum, test) => sum + test.statements.filter((statement) => statement.nPlusOne).length, 0);
    const rows = el("tbody", {});
    const status = el("p", { class: "hint", role: "status" });

    function update() {
      const query = filter.text.trim().toLowerCase();
      const matches = tests.filter((test) =>
        (!filter.result || resultOf(test) === filter.result) &&
        (!query || keyOf(test).toLowerCase().includes(query) ||
          test.statements.some((statement) => (statement.text || "").toLowerCase().includes(query))));
      rows.replaceChildren(...matches.map(testRow));
      status.textContent = tests.length === 0
        ? "No tests recorded."
        : matches.length === 0 ? "No matching tests." : plural(matches.length, "test", "tests");
    }

    const search = el("input", {
      type: "search", id: "search", value: filter.text, placeholder: "Test or SQL",
      oninput: (event) => { filter.text = event.target.value; update(); },
    });
    const result = el("select", {
      id: "result", onchange: (event) => { filter.result = event.target.value; update(); },
    }, el("option", { value: "" }, "All results"),
      Object.entries(RESULTS).map(([value, label]) =>
        el("option", { value, selected: filter.result === value }, label)));

    const list = table("Tests", [text("Test"), text("Result"), text("Growth"), text("Queries")], []);
    list.querySelector("tbody").replaceWith(rows);
    list.classList.add("stacked");
    update();
    return [
      el("h1", {}, "Query report"),
      el("dl", { class: "stats" },
        stat(tests.length, "tests measured"),
        stat(count("violated"), "violated limits", "bad"),
        stat(count("failed"), "failed for other reasons", "warn"),
        stat(nPlusOne, "N+1 queries", "bad")),
      data.comparison ? el("p", {}, "Baseline comparison: ", comparisonLink()) : null,
      el("div", { class: "toolbar" },
        el("div", { class: "field field-wide" }, el("label", { for: "search" }, "Search"), search),
        el("div", { class: "field" }, el("label", { for: "result" }, "Result"), result)),
      status,
      list,
      environment(),
    ];
  }

  function testRow(test) {
    const result = resultOf(test);
    return el("tr", {},
      el("th", { scope: "row" },
        el("a", { href: "#/test/" + encodeURIComponent(keyOf(test)) }, nameOf(test.id)),
        test.module ? el("span", { class: "module" }, test.module) : null),
      el("td", {}, badge(result, RESULTS[result])),
      el("td", {}, test.growth ? growthLabel(test.growth.type) : ""),
      el("td", {}, test.samples.map((sample) =>
        el("span", { class: "sample" },
          sample.size === undefined ? null : el("span", { class: "size" }, "size " + sample.size), " ",
          queryCount(sample)))));
  }

  function growthLabel(type) {
    return type.charAt(0) + type.slice(1).toLowerCase();
  }

  function environment() {
    const entries = Object.entries(data.report.environment || {});
    return entries.length === 0 ? null : section("Environment",
      el("dl", { class: "facts" }, entries.map(([name, versions]) =>
        [el("dt", {}, name), el("dd", {}, versions.join(", "))])));
  }

  function comparisonLink() {
    return el("a", { href: "#/comparison" }, VERDICTS[data.comparison.verdict] || "unknown");
  }

  function testDetails(test) {
    const result = resultOf(test);
    const scaling = test.kind === "SCALING";
    const facts = [["Test", keyOf(test)], ["Database", test.databases.join(", ") || "unknown"]];
    Object.entries(test.limits || {}).forEach(([name, value]) => facts.push(["@" + name.charAt(0).toUpperCase() + name.slice(1), value]));
    if (test.growth) {
      facts.push(["Growth", growthLabel(test.growth.type) + ". " + test.growth.explanation]);
    }
    if (test.failureType) {
      facts.push(["Failure", test.failureType]);
    }
    return [
      back(),
      el("h1", {}, nameOf(test.id), " ", badge(result, RESULTS[result])),
      el("dl", { class: "facts" }, facts.map(([name, value]) =>
        [el("dt", {}, name), el("dd", {}, String(value))])),
      test.violations.length === 0 ? null : section("Violated limits",
        test.violations.map((violation) => el("pre", { class: "violation" }, violation))),
      section("Measurements", table("Counts for each measurement",
        [scaling ? number("Size") : number("Measurement"), number("Queries"), number("Statements"),
          number("Failed"), number("Time")],
        test.samples.map((sample, index) => el("tr", {},
          el("th", { scope: "row", class: "number" }, String(scaling ? sample.size : index + 1)),
          sample.status === "MEASURED"
            ? [queryCount(sample), sample.statements, sample.failedExecutions, milliseconds(sample.elapsedMicros)]
              .map((value) => el("td", { class: "number" }, String(value)))
            : el("td", { colspan: "4" }, "Not measured"))))),
      section("Statements", test.statements.length === 0
        ? el("p", {}, "No queries recorded.")
        : test.statements.map((statement) => statementDetails(test, statement))),
    ];
  }

  function statementDetails(test, statement) {
    const counts = statement.executions.map((count, index) => {
      const size = test.samples[index].size;
      const measured = test.samples[index].status === "MEASURED";
      return el("span", { class: "sample" },
        size === undefined ? null : el("span", { class: "size" }, "size " + size), " ",
        measured ? String(count) : "not measured");
    });
    return el("article", { class: "statement" },
      el("header", {},
        badge(statement.nPlusOne ? "violated" : "neutral", statement.nPlusOne ? "N+1" : statement.category),
        statement.growth ? el("span", {}, growthLabel(statement.growth)) : null,
        el("span", {}, "longest " + milliseconds(statement.longestMicros))),
      statement.text
        ? el("pre", {}, el("code", {}, statement.text))
        : el("p", { class: "hint" }, "The text was omitted because it could not be redacted."),
      el("p", {}, counts),
      (statement.callSites || []).map((callSite) => el("p", { class: "hint" }, "at " + callSite)));
  }

  function comparisonDetails() {
    const comparison = data.comparison;
    const changed = comparison.tests.filter((test) => test.result !== "UNCHANGED");
    const unchanged = comparison.tests.length - changed.length;
    return [
      back(),
      el("h1", {}, "Baseline comparison: " + (VERDICTS[comparison.verdict] || "unknown")),
      comparison.notes.map((note) => el("p", {}, note)),
      el("p", { class: "hint" }, plural(unchanged, "test is", "tests are") + " unchanged."),
      changed.map((test) => el("article", { class: "statement" },
        el("header", {}, badge(test.result, CHANGES[test.result] || test.result),
          el("strong", {}, nameOf(test.key))),
        el("ul", {}, test.reasons.concat(test.notes).map((reason) => el("li", {}, reason))),
        test.statements.length === 0 ? null : table("Changed statements",
          [text("Statement"), number("Baseline"), number("Current")],
          test.statements.map((change) => el("tr", {},
            el("td", {}, el("code", {}, change.label)),
            el("td", { class: "number" }, String(change.before)),
            el("td", { class: "number" }, String(change.after))))))),
    ];
  }

  function back() {
    return el("p", {}, el("a", { href: "#/" }, "All tests"));
  }

  function page() {
    const route = window.location.hash;
    if (route === "#/comparison" && data.comparison) {
      return comparisonDetails();
    }
    if (route.startsWith("#/test/")) {
      let key;
      try {
        key = decodeURIComponent(route.slice("#/test/".length));
      } catch (error) {
        key = null;
      }
      const test = data.report.tests.find((candidate) => keyOf(candidate) === key);
      return test ? testDetails(test) : [back(), el("h1", {}, "Test not found")];
    }
    return overview();
  }

  function toggleTheme() {
    const root = document.documentElement;
    const dark = root.dataset.theme
      ? root.dataset.theme === "dark"
      : window.matchMedia("(prefers-color-scheme: dark)").matches;
    root.dataset.theme = dark ? "light" : "dark";
  }

  function render(focus) {
    const main = el("main", { tabindex: "-1" },
      page().flat(Infinity).filter((node) => node !== null && node !== undefined));
    const generatedAt = data.report.generatedAt;
    app.replaceChildren(
      el("div", { class: "topbar" },
        el("a", { href: "#/", class: "brand" }, "QuerySlope"),
        generatedAt ? el("time", { datetime: generatedAt }, new Date(generatedAt).toLocaleString("en-GB")) : null,
        el("button", { type: "button", "aria-label": "Switch theme", onclick: toggleTheme }, icon(THEME_ICON))),
      main);
    if (focus) {
      main.focus();
      window.scrollTo(0, 0);
    }
  }

  document.addEventListener("keydown", (event) => {
    const search = document.getElementById("search");
    if (event.key === "/" && search && !/INPUT|SELECT|TEXTAREA/.test(event.target.tagName)) {
      event.preventDefault();
      search.focus();
    }
  });

  embeddedSource.load().then((loaded) => {
    data = loaded;
    render(false);
    window.addEventListener("hashchange", () => render(true));
  }).catch(() => {
    app.replaceChildren(el("main", {}, el("h1", {}, "Failed to load the report."),
      el("p", {}, "The file is incomplete or was changed. Generate the report again.")));
  });
})();
