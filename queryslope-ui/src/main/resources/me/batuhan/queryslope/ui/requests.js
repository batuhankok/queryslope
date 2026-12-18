const requestState = { text: "", filter: "", sort: {}, selected: new Set() };
const REQUEST_FILTERS = [
  ["", "All requests"], ["queries", "With queries"], ["findings", "With findings"], ["errors", "With errors"],
];
const FINDINGS = {
  SUSPECTED_N_PLUS_ONE: ["violated", "N+1 suspected"],
  REPEATED_IDENTICAL_QUERY: ["inconclusive", "Identical query repeated"],
  REPEATED_QUERY: ["inconclusive", "Repeated query"],
  REPEATED_BATCH_LOOKUP: ["neutral", "Batch lookup"],
  SLOW_QUERY: ["inconclusive", "Slow query"],
};

function routeOf(request) {
  return request.method + " " + (request.route || "(no matching route)");
}

function hasError(request) {
  return request.failedExecutions > 0 || Boolean(request.failureType) || request.status >= 400;
}

function hasFindings(request) {
  return request.nPlusOne + request.slow + request.repeated > 0;
}

/** Without instrumentation the number of queries is unknown, and with other threads a lower bound. */
function requestQueries(request) {
  if (!request.instrumented) {
    return "unknown";
  }
  return (request.complete && !request.asynchronous ? "" : "at least ") + request.executions;
}

function requestBadges(request) {
  return [
    request.nPlusOne > 0 ? badge("violated", "N+1 suspected") : null,
    request.slow > 0 ? badge("inconclusive", "Slow query") : null,
    request.repeated > 0 ? badge("inconclusive", "Repeated query") : null,
    request.failedExecutions > 0 ? badge("failed", "Failed query") : null,
    request.asynchronous ? badge("neutral", "Asynchronous") : null,
  ];
}

function statusOf(request) {
  return request.status === undefined ? "unknown" : String(request.status);
}

function requestLink(request) {
  return el("a", { href: "#/requests/" + request.id }, routeOf(request));
}

function liveUnavailable() {
  return [
    el("h1", {}, "Requests"),
    el("p", {}, source.live
      ? "This server shows a report. Requests are recorded by a running Spring Boot application."
      : "A saved report contains no live requests."),
    hint("Add queryslope-spring-boot-starter to the application and set queryslope.enabled to true."),
  ];
}

function requestList(state) {
  if (!state.requests) {
    return { nodes: liveUnavailable() };
  }
  const status = hint();
  status.setAttribute("role", "status");
  const compare = el("p", {});
  const table = dataTable("Requests", [
    { label: "Compare", cell: (request) => el("input", {
      type: "checkbox", checked: requestState.selected.has(request.id),
      "aria-label": "Compare request " + request.id,
      onchange: (event) => {
        requestState.selected[event.target.checked ? "add" : "delete"](request.id);
        updateComparison();
      },
    }) },
    { label: "Request", value: routeOf, cell: requestLink },
    { label: "Started", value: (request) => request.id, cell: (request) => clock(request.startedAt) },
    { label: "Status", value: (request) => request.status || 0, cell: statusOf },
    { label: "Queries", numeric: true, value: (request) => request.executions, cell: requestQueries },
    { label: "Query time", numeric: true, value: (request) => request.executionMicros, cell: (request) => milliseconds(request.executionMicros) },
    { label: "Total time", numeric: true, value: (request) => request.elapsedMicros, cell: (request) => milliseconds(request.elapsedMicros) },
    { label: "Findings", cell: requestBadges },
  ], requestState.sort, { stacked: true, header: 1, key: (request) => request.id });

  function updateComparison() {
    const ids = [...requestState.selected].sort((a, b) => a - b);
    compare.replaceChildren(ids.length === 2
      ? el("a", { href: "#/requests/compare/" + ids.join("/") }, "Compare the selected requests")
      : el("span", { class: "hint" }, "Select two requests to compare them."));
  }

  function update() {
    const known = new Set(state.requests.map((request) => request.id));
    [...requestState.selected].filter((id) => !known.has(id)).forEach((id) => requestState.selected.delete(id));
    const query = requestState.text.trim().toLowerCase();
    const matches = state.requests.filter((request) =>
      (!query || (routeOf(request) + " " + statusOf(request)).toLowerCase().includes(query)) &&
      (requestState.filter !== "queries" || request.executions > 0) &&
      (requestState.filter !== "findings" || hasFindings(request)) &&
      (requestState.filter !== "errors" || hasError(request)));
    table.setRows(matches);
    status.textContent = state.requests.length === 0 ? "No requests recorded."
      : matches.length === 0 ? "No matching requests." : plural(matches.length, "request", "requests");
    updateComparison();
  }

  update();
  return {
    nodes: [
      el("h1", {}, "Requests"),
      toolbar(requestState, "Route or status", "Show", REQUEST_FILTERS, update),
      status, compare, table.element,
    ],
    update,
  };
}

function requestNotes(request) {
  const notes = [];
  if (!request.instrumented) {
    notes.push("No data source is instrumented, so queries cannot be observed.");
  }
  if (request.asynchronous) {
    notes.push("The request continued asynchronously. Queries and time after that point are not included, and the final status is unknown.");
  }
  if (request.unattributedExecutions > 0) {
    notes.push(plural(request.unattributedExecutions, "query", "queries")
      + " ran on threads without a request at the same time. They may belong to this request or to a background task.");
  }
  if (request.droppedExecutions > 0) {
    notes.push("The timeline shows the first " + plural(request.timeline.length, "query", "queries")
      + ". Details of " + request.droppedExecutions + " more were dropped. The counts are exact.");
  } else if (request.truncated) {
    notes.push("Some statements were grouped because the request executed too many different ones. The counts are exact.");
  }
  return notes.map((note) => el("p", { class: "note" }, note));
}

async function requestDetails(id) {
  const request = await source.request(id);
  return { nodes: [
    back("#/requests", "All requests"),
    el("h1", {}, routeOf(request)),
    requestNotes(request),
    facts([
      ["Started", clock(request.startedAt)],
      ["Status", statusOf(request)],
      ...(request.failureType ? [["Exception", request.failureType]] : []),
      ["Total time", milliseconds(request.elapsedMicros)],
      ["Queries", requestQueries(request)],
      ["Statements", request.statements],
      ["Failed queries", request.failedExecutions],
      ["Query time", milliseconds(request.executionMicros)],
      ["Database", request.databases.join(", ") || "unknown"],
    ]),
    request.timeline.length === 0
      ? section("Timeline", el("p", {}, "No queries recorded."))
      : [
        section("Timeline", timeline(request)),
        section("Statements", request.shapes.map(shapeDetails)),
        section("Executions", executionTable(request)),
      ],
  ] };
}

function shapeDetails(shape) {
  return el("article", { class: "statement" },
    el("header", {},
      shape.findings.length === 0 ? badge("neutral", shape.category)
        : shape.findings.map((finding) => badge(...(FINDINGS[finding.type] || ["neutral", finding.type]))),
      el("span", {}, plural(shape.executions, "execution", "executions")),
      shape.statements === shape.executions ? null : el("span", {}, plural(shape.statements, "statement", "statements")),
      el("span", {}, "total " + milliseconds(shape.totalMicros)),
      el("span", {}, "longest " + milliseconds(shape.longestMicros))),
    sql(shape.text),
    shape.findings.map((finding) => el("p", {}, finding.explanation)),
    shape.callSites.length > 0
      ? shape.callSites.map((callSite) => hint("at " + callSite))
      : hint("The application code that executed this statement is unknown."));
}

function executionTable(request) {
  const shape = (execution) => execution.shapes.map((index) =>
    request.shapes[index].text || "<" + request.shapes[index].category + " text omitted>").join("; ");
  return simpleTable("Executions in order", [
    { label: "Query", numeric: true, cell: (execution) => execution.number },
    { label: "Start", numeric: true, cell: (execution) => milliseconds(execution.startMicros) },
    { label: "Duration", numeric: true, cell: (execution) => milliseconds(execution.durationMicros) },
    { label: "Statement", cell: (execution) => [
      el("code", {}, shape(execution)),
      execution.batch ? hint("Batch of " + plural(execution.statements, "statement", "statements")) : null,
      execution.durationMicros > request.slowQueryMicros ? hint("Slow query") : null,
      execution.failure ? hint("Failed with " + execution.failure) : null,
    ] },
  ], request.timeline.map((execution, index) => ({ ...execution, number: index + 1 })));
}

async function requestComparison(firstId, secondId) {
  const [first, second] = await Promise.all([source.request(firstId), source.request(secondId)]);
  const statements = new Map();
  [first, second].forEach((request, side) => request.shapes.forEach((shape) => {
    const key = shape.fingerprint || shape.category;
    const entry = statements.get(key) || { shape, counts: [0, 0] };
    entry.counts[side] += shape.executions;
    statements.set(key, entry);
  }));
  const rows = [...statements.values()]
    .sort((a, b) => Math.abs(b.counts[1] - b.counts[0]) - Math.abs(a.counts[1] - a.counts[0]));
  const metrics = [
    ["Status", statusOf], ["Queries", requestQueries], ["Statements", (request) => request.statements],
    ["Query time", (request) => milliseconds(request.executionMicros)],
    ["Total time", (request) => milliseconds(request.elapsedMicros)],
  ];
  const titles = [first, second].map((request) => routeOf(request) + ", request " + request.id);
  return { nodes: [
    back("#/requests", "All requests"),
    el("h1", {}, "Request comparison"),
    first.route === second.route && first.method === second.method ? null
      : el("p", { class: "note" }, "The requests have different routes."),
    simpleTable("Totals", [
      { label: "", cell: (row) => row[0] },
      { label: titles[0], numeric: true, cell: (row) => row[1](first) },
      { label: titles[1], numeric: true, cell: (row) => row[1](second) },
    ], metrics),
    section("Executions by statement", rows.length === 0 ? el("p", {}, "No queries recorded.")
      : simpleTable("Executions by statement", [
        { label: "Statement", cell: (row) => el("code", {}, row.shape.text || "<" + row.shape.category + " text omitted>") },
        { label: titles[0], numeric: true, cell: (row) => row.counts[0] },
        { label: titles[1], numeric: true, cell: (row) => row.counts[1] },
      ], rows)),
  ] };
}

function routeSummary(requests) {
  const routes = new Map();
  for (const request of requests) {
    const key = routeOf(request);
    const entry = routes.get(key) || { key, latest: request, count: 0, queries: 0, longest: 0 };
    entry.count++;
    entry.queries = Math.max(entry.queries, request.executions);
    entry.longest = Math.max(entry.longest, request.elapsedMicros);
    routes.set(key, entry);
  }
  return [...routes.values()].sort((a, b) => b.queries - a.queries || b.longest - a.longest);
}
