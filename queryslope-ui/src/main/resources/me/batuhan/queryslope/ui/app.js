const THEME_KEY = "queryslope-theme";
const THEMES = [["", "Same as the system"], ["light", "Light"], ["dark", "Dark"]];
const THEME_ICON = "M12 3a9 9 0 1 0 0 18zM12 3a9 9 0 0 1 0 18";
const UPDATE_INTERVAL = 500;

const app = document.getElementById("app");
const state = {};
let view = {};
let navigation = 0;

/** Storage may be unavailable, for example for local files. */
function storedTheme() {
  try {
    return window.localStorage.getItem(THEME_KEY) || "";
  } catch (error) {
    return "";
  }
}

function applyTheme(theme) {
  if (theme) {
    document.documentElement.dataset.theme = theme;
  } else {
    delete document.documentElement.dataset.theme;
  }
  try {
    window.localStorage.setItem(THEME_KEY, theme);
  } catch (error) {
    // The choice then applies to this page view only.
  }
}

function toggleTheme() {
  const current = document.documentElement.dataset.theme;
  const dark = current ? current === "dark" : window.matchMedia("(prefers-color-scheme: dark)").matches;
  applyTheme(dark ? "light" : "dark");
  const field = document.getElementById("theme");
  if (field) {
    field.value = dark ? "light" : "dark";
  }
}

function overview() {
  const requests = el("div", {});

  function update() {
    if (!state.requests) {
      return;
    }
    const count = (predicate) => state.requests.filter(predicate).length;
    requests.replaceChildren(section("Requests",
      el("dl", { class: "stats" },
        stat(state.requests.length, "requests recorded"),
        stat(count((request) => request.nPlusOne > 0), "with suspected N+1 queries", "bad"),
        stat(count((request) => request.slow > 0), "with slow queries", "warn"),
        stat(count(hasError), "with errors", "warn")),
      state.requests.length === 0
        ? el("p", {}, "No requests recorded. Send a request to the application.")
        : simpleTable("Routes by number of queries", [
          { label: "Route", cell: (route) => el("a", { href: "#/requests/" + route.latest.id }, route.key) },
          { label: "Requests", numeric: true, cell: (route) => route.count },
          { label: "Most queries", numeric: true, cell: (route) => route.queries },
          { label: "Longest time", numeric: true, cell: (route) => milliseconds(route.longest) },
        ], routeSummary(state.requests))));
  }

  update();
  return {
    nodes: [
      el("h1", {}, "Overview"),
      state.requests ? requests : null,
      state.report
        ? section("Test report", reportStats(state.report), comparisonSummary(state),
          el("p", {}, el("a", { href: "#/tests" }, "Show the tests")))
        : state.reportError ? section("Test report", el("p", { class: "note" }, state.reportError)) : null,
    ],
    update,
  };
}

function settings() {
  const message = el("p", { role: "status" });

  async function clear() {
    try {
      await source.clearRequests();
      message.textContent = "The history was cleared.";
    } catch (error) {
      message.textContent = "Failed to clear the history.";
    }
  }

  const effective = Object.entries(state.settings || {});
  return { nodes: [
    el("h1", {}, "Settings"),
    section("Appearance", el("div", { class: "field" }, el("label", { for: "theme" }, "Theme"),
      select({ id: "theme", onchange: (event) => applyTheme(event.target.value) }, THEMES,
        document.documentElement.dataset.theme || ""))),
    state.requests ? section("Request history",
      el("button", { type: "button", onclick: clear }, "Clear the history"), message) : null,
    effective.length > 0 ? section("Application settings", facts(effective),
      hint("Change these values in the configuration of the application and restart it.")) : null,
    source.live ? null : hint("This is a saved report. Live requests require a running application."),
  ] };
}

function routes(path) {
  const parts = path.split("/").filter(Boolean);
  const number = (value) => /^\d{1,15}$/.test(value || "");
  switch (parts[0]) {
    case undefined:
      return overview();
    case "requests":
      if (parts.length === 1 || !state.requests) {
        return requestList(state);
      }
      if (parts[1] === "compare" && number(parts[2]) && number(parts[3])) {
        return requestComparison(parts[2], parts[3]);
      }
      return number(parts[1]) ? requestDetails(parts[1]) : notFound();
    case "tests":
      return testList(state);
    case "test":
      return testDetails(decodeURIComponent(path.slice("/test/".length)), state);
    case "regressions":
      return regressions(state);
    case "settings":
      return settings();
    default:
      return notFound();
  }
}

function notFound() {
  return { nodes: [back("#/", "Overview"), el("h1", {}, "Page not found")] };
}

function navigationBar(path) {
  const entries = [
    ["/", "Overview", true],
    ["/requests", "Requests", Boolean(state.requests)],
    ["/tests", "Tests", Boolean(state.report || state.reportError)],
    ["/regressions", "Regressions", Boolean(state.comparison || state.comparisonError)],
    ["/settings", "Settings", true],
  ];
  const active = (target) => target === "/" ? path === "/"
    : path === target || path.startsWith(target + "/") || (target === "/tests" && path.startsWith("/test/"));
  return el("nav", { "aria-label": "Main" }, entries.filter(([, , available]) => available).map(([target, label]) =>
    el("a", { href: "#" + target, "aria-current": active(target) ? "page" : undefined }, label)));
}

function connectionStatus() {
  if (!state.requests) {
    const generatedAt = state.report && state.report.generatedAt;
    return generatedAt
      ? el("time", { class: "hint", datetime: generatedAt }, new Date(generatedAt).toLocaleString("en-GB")) : null;
  }
  return el("span", { class: "connection" + (state.connected ? " connected" : ""), role: "status" },
    state.connected ? "Connected" : "Disconnected. Reconnecting.");
}

async function render(focus) {
  const path = window.location.hash.slice(1) || "/";
  const current = ++navigation;
  const main = el("main", { tabindex: "-1" });
  view = {};
  app.replaceChildren(
    el("header", { class: "topbar" },
      el("a", { href: "#/", class: "brand" },
        el("img", { src: document.querySelector("link[rel=icon]").href, alt: "" }), "QuerySlope"),
      navigationBar(path),
      el("div", { id: "connection" }, connectionStatus()),
      el("button", { type: "button", class: "icon-button", "aria-label": "Switch theme", onclick: toggleTheme }, icon(THEME_ICON))),
    main);
  let result;
  try {
    result = routes(path);
    if (result instanceof Promise) {
      main.append(el("p", {}, "Loading the request."));
      result = await result;
    }
  } catch (error) {
    result = { nodes: [back("#/", "Overview"), el("h1", {}, "Failed to load the page."), el("p", {}, error.message)] };
  }
  if (current !== navigation) {
    return;
  }
  view = result;
  main.replaceChildren(...result.nodes.flat(Infinity).filter((node) => node !== null && node !== undefined));
  if (focus) {
    main.focus();
    window.scrollTo(0, 0);
  }
}

/** Combines changes that follow each other closely into one update. */
function watchRequests() {
  let scheduled = false;

  async function update() {
    scheduled = false;
    try {
      state.requests = (await source.requests()).requests;
    } catch (error) {
      // The connection status already tells that the server is unavailable.
      return;
    }
    if (view.update) {
      view.update();
    }
  }

  source.subscribe(
    () => {
      if (!scheduled) {
        scheduled = true;
        window.setTimeout(update, UPDATE_INTERVAL);
      }
    },
    (connected) => {
      state.connected = connected;
      const status = document.getElementById("connection");
      if (status) {
        status.replaceChildren(connectionStatus());
      }
    });
}

document.addEventListener("keydown", (event) => {
  const search = document.getElementById("search");
  if (event.key === "/" && search && !/INPUT|SELECT|TEXTAREA/.test(event.target.tagName)) {
    event.preventDefault();
    search.focus();
  }
});

async function start() {
  applyTheme(storedTheme());
  try {
    Object.assign(state, await source.load());
    if (state.live) {
      state.requests = (await source.requests()).requests;
    }
  } catch (error) {
    app.replaceChildren(el("main", {}, el("h1", {}, "Failed to load the data."), el("p", {}, source.live
      ? "The server does not respond. Reload the page after it was started."
      : "The file is incomplete or was changed. Generate the report again.")));
    return;
  }
  render(false);
  window.addEventListener("hashchange", () => render(true));
  if (state.requests) {
    watchRequests();
  }
}

start();
