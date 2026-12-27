const testState = { text: "", filter: "", sort: {} };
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

function keyOf(test) {
  return test.module ? test.module + ":" + test.id : test.id;
}

function nameOf(id) {
  const signature = id.replace(/\(.*\)/, "");
  const hash = signature.indexOf("#");
  return hash < 0 ? signature : signature.slice(signature.lastIndexOf(".", hash) + 1);
}

function testLink(key, name) {
  return el("a", { href: "#/test/" + encodeURIComponent(key) }, name);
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

/** Distinguishes a measured zero, a lower bound and a missing measurement. */
function queryCount(sample) {
  if (sample.status !== "MEASURED") {
    return "not measured";
  }
  return (sample.complete ? "" : "at least ") + sample.executions;
}

function mostQueries(test) {
  return Math.max(-1, ...test.samples.map((sample) => sample.status === "MEASURED" ? sample.executions : -1));
}

function growthLabel(type) {
  return type.charAt(0) + type.slice(1).toLowerCase();
}

function sampleValue(size, value) {
  return el("span", { class: "sample" },
    size === undefined ? null : el("span", { class: "size" }, "size " + size), " ", value);
}

function reportUnavailable(state, title) {
  return [
    el("h1", {}, title),
    state.reportError ? el("p", { class: "note" }, state.reportError) : el("p", {}, "No report is loaded."),
    state.reportError ? null
      : hint("Set queryslope.report-file to the report.json file of a test run to show its results here."),
  ];
}

function reportStats(report) {
  const count = (result) => report.tests.filter((test) => resultOf(test) === result).length;
  const nPlusOne = report.tests.reduce(
    (sum, test) => sum + test.statements.filter((statement) => statement.nPlusOne).length, 0);
  return el("dl", { class: "stats" },
    stat(report.tests.length, "tests measured"),
    stat(count("violated"), "violated limits", "bad"),
    stat(count("failed"), "failed for other reasons", "warn"),
    stat(nPlusOne, "N+1 queries", "bad"));
}

function testList(state) {
  if (!state.report) {
    return { nodes: reportUnavailable(state, "Tests") };
  }
  const tests = state.report.tests;
  const status = hint();
  status.setAttribute("role", "status");
  const table = dataTable("Tests", [
    { label: "Test", value: (test) => nameOf(test.id), cell: (test) => [
      testLink(keyOf(test), nameOf(test.id)),
      test.module ? el("span", { class: "module" }, test.module) : null,
    ] },
    { label: "Result", value: resultOf, cell: (test) => badge(resultOf(test), RESULTS[resultOf(test)]) },
    { label: "Growth", value: (test) => test.growth ? test.growth.type : "",
      cell: (test) => test.growth ? growthLabel(test.growth.type) : null },
    { label: "Queries", value: mostQueries,
      cell: (test) => test.samples.map((sample) => sampleValue(sample.size, queryCount(sample))) },
  ], testState.sort, { stacked: true });

  function update() {
    const query = testState.text.trim().toLowerCase();
    const matches = tests.filter((test) =>
      (!testState.filter || resultOf(test) === testState.filter) &&
      (!query || keyOf(test).toLowerCase().includes(query) ||
        test.statements.some((statement) => (statement.text || "").toLowerCase().includes(query))));
    table.setRows(matches);
    status.textContent = tests.length === 0 ? "No tests recorded."
      : matches.length === 0 ? "No matching tests." : plural(matches.length, "test", "tests");
  }

  update();
  return { nodes: [
    el("h1", {}, "Tests"),
    toolbar(testState, "Test or SQL", "Result", [["", "All results"], ...Object.entries(RESULTS)], update),
    status,
    table.element,
    environment(state.report),
  ] };
}

function environment(report) {
  const entries = Object.entries(report.environment || {});
  return entries.length === 0 ? null : section("Environment",
    facts(entries.map(([name, versions]) => [name, versions.join(", ")])));
}

/** Finds the counts of the baseline, which the comparison stores with a label such as "Size 10". */
function baselineOf(state, key) {
  const comparison = state.comparison && state.comparison.tests.find((test) => test.key === key);
  return (comparison ? comparison.samples : [])
    .map((change) => ({ size: /^Size (\d+)$/.exec(change.label), count: change.before }))
    .filter((point) => point.size)
    .map((point) => ({ size: Number(point.size[1]), count: point.count }));
}

function testDetails(key, state) {
  const test = state.report && state.report.tests.find((candidate) => keyOf(candidate) === key);
  if (!test) {
    return { nodes: [back("#/tests", "All tests"), el("h1", {}, "Test not found")] };
  }
  const result = resultOf(test);
  const scaling = test.kind === "SCALING";
  return { nodes: [
    back("#/tests", "All tests"),
    el("h1", {}, nameOf(test.id), " ", badge(result, RESULTS[result])),
    facts([
      ["Test", keyOf(test)],
      ["Database", test.databases.join(", ") || "unknown"],
      ...Object.entries(test.limits || {}).map(([name, value]) =>
        ["@" + name.charAt(0).toUpperCase() + name.slice(1), value]),
      ...(test.growth ? [["Growth", growthLabel(test.growth.type) + ". " + test.growth.explanation]] : []),
      ...(test.failureType ? [["Exception", test.failureType]] : []),
    ]),
    test.violations.length === 0 ? null : section("Violated limits",
      test.violations.map((violation) => el("pre", { class: "violation" }, violation))),
    scaling ? section("Growth", scalingChart(test.samples, baselineOf(state, key))) : null,
    section("Measurements", simpleTable("Counts for each measurement", [
      { label: scaling ? "Size" : "Measurement", numeric: true, cell: ([sample, index]) => scaling ? sample.size : index + 1 },
      { label: "Queries", numeric: true, cell: ([sample]) => queryCount(sample) },
      { label: "Statements", numeric: true, cell: ([sample]) => measured(sample, sample.statements) },
      { label: "Rows", numeric: true, cell: ([sample]) => measured(sample, known(sample.rows)) },
      { label: "Values", numeric: true, cell: ([sample]) => measured(sample, known(sample.values)) },
      { label: "Failed", numeric: true, cell: ([sample]) => measured(sample, sample.failedExecutions) },
      { label: "Time", numeric: true, cell: ([sample]) => measured(sample, milliseconds(sample.elapsedMicros)) },
    ], test.samples.map((sample, index) => [sample, index]))),
    section("Statements", test.statements.length === 0
      ? el("p", {}, "No queries recorded.")
      : test.statements.map((statement) => statementDetails(test, statement))),
  ] };
}

function measured(sample, value) {
  return sample.status === "MEASURED" ? value : "not measured";
}

/** Reports of version 1.0 do not contain rows and values. */
function known(count) {
  return count === undefined ? "unknown" : count;
}

function statementDetails(test, statement) {
  return el("article", { class: "statement" },
    el("header", {},
      badge(statement.nPlusOne ? "violated" : "neutral", statement.nPlusOne ? "N+1" : statement.category),
      statement.growth ? el("span", {}, growthLabel(statement.growth)) : null,
      el("span", {}, "longest " + milliseconds(statement.longestMicros))),
    sql(statement.text),
    el("p", {}, statement.executions.map((count, index) =>
      sampleValue(test.samples[index].size, measured(test.samples[index], statement.rows
        ? count + " (" + plural(statement.rows[index], "row", "rows") + ", "
          + plural(statement.values[index], "value", "values") + ")" : count)))),
    (statement.callSites || []).map((callSite) => hint("at " + callSite)));
}

function comparisonSummary(state) {
  if (state.comparisonError) {
    return el("p", { class: "note" }, state.comparisonError);
  }
  return state.comparison ? el("p", {}, "Baseline comparison: ",
    el("a", { href: "#/regressions" }, VERDICTS[state.comparison.verdict] || "unknown")) : null;
}

function regressions(state) {
  const comparison = state.comparison;
  if (!comparison) {
    return { nodes: [
      el("h1", {}, "Regressions"),
      comparisonSummary(state) || el("p", {}, "This report was not compared with a baseline."),
    ] };
  }
  const changed = comparison.tests.filter((test) => test.result !== "UNCHANGED" && test.result !== "ADDED");
  const count = (result) => comparison.tests.filter((test) => test.result === result).length;
  return { nodes: [
    el("h1", {}, "Baseline comparison: " + (VERDICTS[comparison.verdict] || "unknown")),
    el("dl", { class: "stats" },
      stat(count("REGRESSED"), "regressed", "bad"),
      stat(count("INCONCLUSIVE"), "inconclusive", "warn"),
      stat(count("IMPROVED"), "improved"),
      stat(count("UNCHANGED"), "unchanged"),
      stat(count("ADDED"), "not part of the baseline")),
    comparison.notes.map((note) => el("p", {}, note)),
    changed.slice(0, PAGE_SIZE).map((test) => changeDetails(test, state)),
    changed.length > PAGE_SIZE ? hint("Only the first " + PAGE_SIZE + " changed tests are shown.") : null,
  ] };
}

function changeDetails(test, state) {
  const current = state.report.tests.some((candidate) => keyOf(candidate) === test.key);
  return el("article", { class: "statement" },
    el("header", {}, badge(test.result, CHANGES[test.result] || test.result),
      current ? testLink(test.key, nameOf(test.key)) : el("strong", {}, nameOf(test.key))),
    el("ul", {}, test.reasons.concat(test.notes).map((reason) => el("li", {}, reason))),
    test.statements.length === 0 ? null : simpleTable("Changed statements", [
      { label: "Statement", cell: (change) => el("code", {}, change.label) },
      { label: "Baseline", numeric: true, cell: (change) => change.before },
      { label: "Current", numeric: true, cell: (change) => change.after },
    ], test.statements));
}
