const CHART_MARGIN = { top: 16, right: 24, bottom: 48, left: 56 };
const TIMELINE_ROWS = 12;

/**
 * Draws a chart for the available width and again when the width changes. Marks can be explored with
 * the pointer or, after focusing the chart, with the arrow keys.
 */
function chart(label, height, draw) {
  const tooltip = el("div", { class: "tooltip", role: "status", hidden: true });
  const container = el("figure", { class: "chart" });
  let marks = [];
  let current = -1;
  let width = 0;

  function show(index) {
    if (current >= 0 && marks[current]) {
      marks[current].element.classList.remove("selected");
    }
    current = index;
    tooltip.hidden = index < 0;
    if (index < 0) {
      return;
    }
    const mark = marks[index];
    mark.element.classList.add("selected");
    tooltip.replaceChildren(el("strong", {}, mark.value), " ", mark.text);
    tooltip.style.left = Math.max(0, Math.min(mark.x - tooltip.offsetWidth / 2, width - tooltip.offsetWidth)) + "px";
    tooltip.style.top = Math.max(0, mark.y - tooltip.offsetHeight - 12) + "px";
  }

  function nearest(event) {
    const bounds = container.getBoundingClientRect();
    const x = event.clientX - bounds.left;
    const y = event.clientY - bounds.top;
    let best = -1;
    let bestDistance = 24;
    marks.forEach((mark, index) => {
      const dx = Math.max(mark.x - mark.reach - x, 0, x - mark.x - mark.reach);
      const distance = Math.hypot(dx, mark.y - y);
      if (distance < bestDistance) {
        best = index;
        bestDistance = distance;
      }
    });
    return best;
  }

  function render() {
    const result = draw(width);
    marks = result.marks;
    current = -1;
    tooltip.hidden = true;
    const drawing = svg("svg", {
      width, height, role: "img", tabindex: "0", "aria-label": label + " Use the arrow keys to read the values.",
      onpointermove: (event) => show(nearest(event)),
      onpointerleave: () => show(-1),
      onblur: () => show(-1),
      onkeydown: (event) => {
        const step = { ArrowRight: 1, ArrowDown: 1, ArrowLeft: -1, ArrowUp: -1 }[event.key];
        if (step && marks.length > 0) {
          event.preventDefault();
          show(current < 0 ? (step > 0 ? 0 : marks.length - 1)
            : Math.max(0, Math.min(current + step, marks.length - 1)));
        } else if (event.key === "Escape") {
          show(-1);
        }
      },
    }, result.nodes);
    container.replaceChildren(drawing, tooltip);
  }

  new ResizeObserver(() => {
    const available = Math.floor(container.clientWidth);
    if (available > 0 && available !== width) {
      width = available;
      render();
    }
  }).observe(container);
  return container;
}

/** Chooses round tick values. */
function linearTicks(maximum, count) {
  const rough = maximum / count;
  const magnitude = Math.pow(10, Math.floor(Math.log10(rough)));
  const step = [1, 2, 5, 10].map((factor) => factor * magnitude).find((value) => value >= rough);
  const ticks = [];
  for (let value = 0; value <= maximum + step / 1000; value += step) {
    ticks.push(Number(value.toPrecision(12)));
  }
  return ticks;
}

/** A logarithmic scale cannot show zero, so log(n + 1) replaces it if necessary. */
function logScale(values) {
  const shift = values.some((value) => value === 0) ? 1 : 0;
  const position = (value) => Math.log10(value + shift);
  return { position, name: shift ? "log(n + 1) scale" : "logarithmic scale" };
}

function scaled(position, low, high, start, end) {
  const from = position(low);
  const span = position(high) - from;
  return (value) => span === 0 ? (start + end) / 2 : start + (position(value) - from) / span * (end - start);
}

/**
 * Shows the number of queries for each sampled size. Only measured sizes have a mark, and lines end
 * at sizes without a measurement.
 */
function scalingChart(samples, baseline) {
  const sizes = samples.map((sample) => sample.size);
  const series = [{
    name: "Current", kind: "current",
    points: samples.map((sample) => sample.status === "MEASURED"
      ? { size: sample.size, count: sample.executions, complete: sample.complete } : { size: sample.size }),
  }];
  if (baseline.length > 0) {
    series.unshift({ name: "Baseline", kind: "baseline", points: baseline });
  }
  const counts = series.flatMap((one) => one.points).map((point) => point.count)
    .filter((count) => count !== undefined);
  if (counts.length === 0) {
    return hint("No size was measured.");
  }
  const maximum = Math.max(...counts);
  const x = logScale(sizes);
  const logarithmic = maximum > 20;
  const y = logarithmic ? logScale(counts) : { position: (value) => value, name: "linear scale" };
  const height = 280;

  const figure = chart("Queries by dataset size.", height, (width) => {
    const right = width - CHART_MARGIN.right;
    const bottom = height - CHART_MARGIN.bottom;
    const toX = scaled(x.position, sizes[0], sizes[sizes.length - 1], CHART_MARGIN.left + 16, right - 16);
    let ticks = linearTicks(Math.max(maximum, 1), 4).filter(Number.isInteger);
    if (logarithmic) {
      ticks = counts.includes(0) ? [0] : [];
      for (let value = 1; value <= maximum; value *= 10) {
        ticks.push(value);
      }
    }
    const toY = scaled(y.position, ticks[0], Math.max(ticks[ticks.length - 1], maximum), bottom - 10, CHART_MARGIN.top);
    const nodes = ticks.map((tick) => [
      svg("line", { class: "grid", x1: CHART_MARGIN.left, x2: right, y1: toY(tick), y2: toY(tick) }),
      svg("text", { class: "tick tick-y", x: CHART_MARGIN.left - 8, y: toY(tick) + 4 }, tick.toLocaleString("en")),
    ]);
    let lastLabel = -Infinity;
    sizes.forEach((size) => {
      const position = toX(size);
      nodes.push(svg("line", { class: "axis", x1: position, x2: position, y1: bottom, y2: bottom + 4 }));
      if (position - lastLabel >= 40) {
        nodes.push(svg("text", { class: "tick tick-x", x: position, y: bottom + 18 }, size.toLocaleString("en")));
        lastLabel = position;
      }
    });
    nodes.push(svg("line", { class: "axis", x1: CHART_MARGIN.left, x2: right, y1: bottom, y2: bottom }));
    const marks = [];
    for (const one of series) {
      let path = "";
      for (const point of one.points) {
        path += point.count === undefined ? " "
          : (path === "" || path.endsWith(" ") ? "M" : "L") + toX(point.size) + "," + toY(point.count);
      }
      nodes.push(svg("path", { class: "line line-" + one.kind, d: path.trim() }));
      for (const point of one.points.filter((candidate) => candidate.count !== undefined)) {
        const element = svg("circle", {
          class: "point point-" + one.kind + (point.complete === false ? " point-incomplete" : ""),
          cx: toX(point.size), cy: toY(point.count), r: 5,
        });
        nodes.push(element);
        marks.push({
          element, x: toX(point.size), y: toY(point.count), reach: 0,
          value: (point.complete === false ? "at least " : "") + plural(point.count, "query", "queries"),
          text: "for size " + point.size.toLocaleString("en") + (series.length > 1 ? " (" + one.name.toLowerCase() + ")" : ""),
        });
      }
    }
    return { nodes, marks: marks.sort((a, b) => a.x - b.x) };
  });
  const missing = samples.filter((sample) => sample.status !== "MEASURED").map((sample) => sample.size);
  return el("div", {},
    el("p", { class: "axis-title" }, "Queries (" + y.name + ")"),
    figure,
    el("p", { class: "axis-title axis-title-x" }, "Dataset size (" + x.name + ")"),
    series.length > 1 ? legend([["current", "Current"], ["baseline", "Baseline"]]) : null,
    samples.some((sample) => sample.complete === false) ? hint("Hollow points are lower bounds.") : null,
    missing.length > 0 ? hint("Not measured: " + missing.join(", ") + ".") : null);
}

function legend(entries) {
  return el("ul", { class: "legend" }, entries.map(([kind, label]) =>
    el("li", {}, el("span", { class: "key key-" + kind }), label)));
}

/** Shows when each statement ran. One thread runs one statement at a time, so bars never overlap. */
function timeline(request) {
  const executions = request.timeline;
  const order = [];
  executions.forEach((execution) => {
    const shape = execution.shapes[0];
    if (!order.includes(shape)) {
      order.push(shape);
    }
  });
  const rows = order.length > TIMELINE_ROWS ? order.slice(0, TIMELINE_ROWS - 1) : order;
  const rowCount = Math.min(order.length, TIMELINE_ROWS);
  const total = Math.max(request.elapsedMicros, 1);
  const height = rowCount * 40 + 32;
  const kindOf = (execution) => execution.failure ? "failed"
    : execution.durationMicros > request.slowQueryMicros ? "slow" : "normal";

  const figure = chart("Timeline of " + plural(executions.length, "query", "queries") + ".", height, (width) => {
    const toX = (micros) => micros / total * (width - 2);
    const bottom = height - 28;
    const nodes = linearTicks(total / 1000, width < 480 ? 3 : 6).map((tick, index) => {
      const position = toX(tick * 1000);
      return position > width ? [] : [
        svg("line", { class: "grid", x1: position, x2: position, y1: 0, y2: bottom }),
        position > width - 24 ? [] : svg("text", { class: "tick" + (index > 0 ? " tick-x" : ""), x: position, y: bottom + 18 },
          tick.toLocaleString("en")),
      ];
    });
    for (let row = 0; row < rowCount; row++) {
      const shape = request.shapes[rows[row]];
      const label = row < rows.length ? (shape ? shape.text || "<" + shape.category + " text omitted>" : "Empty batch")
        : "Other statements";
      const length = Math.floor(width / 7.5);
      nodes.push(svg("text", { class: "row-label", x: 0, y: row * 40 + 14 },
        label.length > length ? label.slice(0, length - 3) + "..." : label));
    }
    const marks = executions.map((execution, index) => {
      const row = rows.indexOf(execution.shapes[0]);
      const top = (row < 0 ? rowCount - 1 : row) * 40 + 20;
      const start = toX(execution.startMicros);
      const size = Math.max(2, toX(execution.durationMicros));
      const element = svg("rect", { class: "bar bar-" + kindOf(execution), x: start, y: top, width: size, height: 12, rx: 1 });
      nodes.push(element);
      return {
        element, x: start + size / 2, y: top + 6, reach: size / 2,
        value: milliseconds(execution.durationMicros),
        text: "Query " + (index + 1) + " started after " + milliseconds(execution.startMicros)
          + (execution.failure ? " and failed" : kindOf(execution) === "slow" ? " and was slow" : ""),
      };
    });
    return { nodes, marks };
  });
  return el("div", {}, figure,
    el("p", { class: "axis-title axis-title-x" }, "Time since the start of the request (ms)"),
    legend([["normal", "Query"], ["slow", "Slow query"], ["failed", "Failed query"]]),
    hint("Bars show time inside JDBC execute calls. The time between them is not attributed, and includes reading rows."));
}
