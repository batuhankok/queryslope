const PAGE_SIZE = 100;

/** Replaces characters that are invisible or change the direction of the surrounding text. */
function visible(text) {
  return text.replace(/[\u0000-\u0008\u200e\u200f\u202a-\u202e\u2066-\u2069]/g, "\ufffd");
}

function append(element, attributes, children) {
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

/** Creates an element. Text is always inserted as text, never as markup. */
function el(name, attributes, ...children) {
  return append(document.createElement(name), attributes, children);
}

function svg(name, attributes, ...children) {
  return append(document.createElementNS("http://www.w3.org/2000/svg", name), attributes, children);
}

function icon(path) {
  return svg("svg", { viewBox: "0 0 24 24", class: "icon", "aria-hidden": "true" }, svg("path", { d: path }));
}

function badge(kind, label) {
  return el("span", { class: "badge badge-" + kind.toLowerCase() }, label);
}

function plural(count, singular, pluralForm) {
  return count + " " + (count === 1 ? singular : pluralForm);
}

/** Short times get more digits, so that they do not look like zero. */
function milliseconds(micros) {
  if (micros === undefined) {
    return "unknown";
  }
  return micros === 0 ? "0 ms" : (micros / 1000).toFixed(micros < 1000 ? 2 : 1) + " ms";
}

function clock(instant) {
  return el("time", { datetime: instant }, new Date(instant).toLocaleTimeString("en-GB"));
}

function section(title, ...content) {
  return el("section", {}, el("h2", {}, title), ...content);
}

function hint(...content) {
  return el("p", { class: "hint" }, ...content);
}

function stat(value, label, kind) {
  return el("div", { class: "stat" + (kind && value > 0 ? " stat-" + kind : "") },
    el("dd", {}, value.toLocaleString("en")), el("dt", {}, label));
}

function facts(entries) {
  return el("dl", { class: "facts" }, entries.map(([name, value]) =>
    [el("dt", {}, name), el("dd", {}, value instanceof Node ? value : String(value))]));
}

function back(href, label) {
  return el("p", {}, el("a", { href }, label));
}

function sql(text) {
  return text
    ? el("pre", {}, el("code", {}, text))
    : hint("The text was omitted because it could not be redacted.");
}

function select(attributes, options, selected) {
  return el("select", attributes, options.map(([value, label]) =>
    el("option", { value, selected: value === selected }, label)));
}

/**
 * Creates a search field and a filter that remember their values in a state object.
 */
function toolbar(state, searchLabel, filterLabel, options, onChange) {
  return el("div", { class: "toolbar" },
    el("div", { class: "field field-wide" },
      el("label", { for: "search" }, "Search"),
      el("input", {
        type: "search", id: "search", value: state.text, placeholder: searchLabel,
        oninput: (event) => { state.text = event.target.value; onChange(); },
      })),
    el("div", { class: "field" },
      el("label", { for: "filter" }, filterLabel),
      select({ id: "filter", onchange: (event) => { state.filter = event.target.value; onChange(); } },
        options, state.filter)));
}

/**
 * Creates a table whose rows can be replaced. Columns with a value function can be sorted. The sort
 * order is kept in a state object, and long tables are shown in parts.
 */
function dataTable(caption, columns, state, options) {
  const { stacked, header: headerIndex = 0, key } = options || {};
  const body = el("tbody", {});
  const more = el("button", { type: "button", hidden: true, onclick: () => { limit += PAGE_SIZE; render(); } });
  const headers = columns.map((column, index) => {
    const attributes = { scope: "col", class: column.numeric ? "number" : undefined };
    if (!column.value) {
      return el("th", attributes, column.label);
    }
    return el("th", attributes, el("button", {
      type: "button", class: "sort",
      onclick: () => {
        state.descending = state.column === index ? !state.descending : Boolean(column.numeric);
        state.column = index;
        render();
      },
    }, column.label));
  });
  let rows = [];
  let limit = PAGE_SIZE;

  function sorted() {
    const column = columns[state.column];
    if (!column) {
      return rows;
    }
    const direction = state.descending ? -1 : 1;
    // Array.sort is stable, so equal rows keep their original order.
    return rows.slice().sort((a, b) => {
      const left = column.value(a);
      const right = column.value(b);
      return left < right ? -direction : left > right ? direction : 0;
    });
  }

  /** Finds the focused control by its row and column, because an update replaces all rows. */
  function focusedCell() {
    const active = document.activeElement;
    const row = key && body.contains(active) && active.closest("tr");
    return row ? "[data-key='" + CSS.escape(row.dataset.key) + "'] > :nth-child("
      + ([...row.children].indexOf(active.parentElement) + 1) + ") > " + active.localName : null;
  }

  function render() {
    headers.forEach((header, index) => {
      if (columns[index].value) {
        header.setAttribute("aria-sort",
          state.column === index ? (state.descending ? "descending" : "ascending") : "none");
      }
    });
    const focused = focusedCell();
    body.replaceChildren(...sorted().slice(0, limit).map((row) =>
      el("tr", { "data-key": key && key(row) }, columns.map((column, index) =>
        el(index === (headerIndex) ? "th" : "td", {
          scope: index === (headerIndex) ? "row" : undefined,
          class: column.numeric ? "number" : undefined,
          "data-label": column.label,
        }, column.cell(row))))));
    const target = focused && body.querySelector(focused);
    if (target) {
      target.focus();
    }
    more.hidden = rows.length <= limit;
    more.textContent = "Show more (" + (rows.length - limit) + " remaining)";
  }

  return {
    element: el("div", {},
      el("div", {
        class: "scroll" + (stacked ? " stacked" : ""),
        tabindex: "0", role: "region", "aria-label": caption,
      }, el("table", {}, el("caption", {}, caption), el("thead", {}, el("tr", {}, headers)), body)),
      more),
    setRows(values) {
      rows = values;
      render();
    },
  };
}

function simpleTable(caption, columns, rows) {
  const table = dataTable(caption, columns, {});
  table.setRows(rows);
  return table.element;
}
