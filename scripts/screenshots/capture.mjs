// Captures the images of the documentation from the dashboard. Run it by hand after a visible change,
// as described in CONTRIBUTING.md. The fixtures are recorded results of the example projects, so that
// unchanged code produces the same images.
import { execFileSync, spawn } from "node:child_process";
import { cpSync, globSync, mkdirSync, mkdtempSync, readFileSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";
import { chromium } from "playwright";

const here = dirname(fileURLToPath(import.meta.url));
const root = join(here, "../..");
const images = join(root, "docs/images");
const [jar] = globSync(join(root, "queryslope-cli/target/queryslope-cli-*.jar"))
  .filter((file) => !/-(sources|javadoc)\.jar$/.test(file));
if (!jar) {
  throw new Error("Build queryslope-cli first: ./mvnw -pl queryslope-cli -am package -DskipTests");
}

const work = mkdtempSync(join(tmpdir(), "queryslope-"));
const environment = { ...process.env, CI: "false" };
cpSync(join(here, "fixtures"), work, { recursive: true });
mkdirSync(images, { recursive: true });

function fixture(name) {
  return JSON.parse(readFileSync(join(here, "fixtures", name), "utf8"));
}

function serve() {
  const server = spawn("java", ["-jar", jar, "serve", "report.json", "--baseline", "baseline.json",
    "--port", "0"], { cwd: work, env: environment });
  return new Promise((resolve, reject) => {
    let output = "";
    const read = (data) => {
      output += data;
      const address = /available at (\S+)/.exec(output);
      if (address) {
        resolve({ server, url: address[1] + "/" });
      }
    };
    server.stdout.on("data", read);
    server.stderr.on("data", read);
    server.on("exit", () => reject(new Error("The server did not start: " + output)));
  });
}

/** Replaces the live endpoints with recorded responses. */
async function replayRequests(page) {
  const { requests } = fixture("requests.json");
  await page.addInitScript(() => {
    window.EventSource = class extends EventTarget {
      constructor() {
        super();
        window.setTimeout(() => this.dispatchEvent(new Event("open")));
      }
    };
  });
  await page.route("**/api/dashboard", (route) => route.fulfill({ json: fixture("dashboard.json") }));
  await page.route("**/api/requests", (route) => route.fulfill({
    json: { requests: requests.map(({ summary }) => summary) },
  }));
  await page.route("**/api/requests/*", (route) => {
    const id = route.request().url().split("/").pop();
    return route.fulfill({ json: requests.find(({ summary }) => String(summary.id) === id).details });
  });
}

async function capture(browser, name, url, { live = false, theme = "light", width = 1200, height, prepare } = {}) {
  const context = await browser.newContext({
    viewport: { width, height: height ?? 500 },
    deviceScaleFactor: 2,
    colorScheme: theme,
    reducedMotion: "reduce",
    locale: "en-GB",
    timezoneId: "UTC",
  });
  const page = await context.newPage();
  page.on("pageerror", (error) => {
    throw error;
  });
  if (live) {
    await replayRequests(page);
  }
  await page.goto(url);
  await page.locator("h1").waitFor();
  if (prepare) {
    await prepare(page);
  }
  await page.screenshot({ path: join(images, name + ".png"), fullPage: height === undefined });
  await context.close();
  console.log("docs/images/" + name + ".png");
}

/** Shows the output of a command that is executed now. */
async function captureTerminal(browser, name, command, args) {
  let output;
  try {
    output = execFileSync("java", ["-jar", jar, ...args], { cwd: work, env: environment, encoding: "utf8" });
  } catch (error) {
    output = error.stdout;
  }
  const page = await browser.newPage({ viewport: { width: 1100, height: 100 }, deviceScaleFactor: 2 });
  await page.setContent(`<style>
    body { margin: 0; background: #16181d; }
    pre { margin: 0; padding: 24px; color: #e6e8ec; font: 14px/1.5 ui-monospace, Menlo, Consolas, monospace;
      white-space: pre-wrap; overflow-wrap: anywhere; }
  </style><pre></pre>`);
  await page.locator("pre").evaluate((element, text) => {
    element.textContent = text;
  }, `$ ${command}\n${output.trimEnd()}`);
  await page.locator("pre").screenshot({ path: join(images, name + ".png") });
  await page.close();
  console.log("docs/images/" + name + ".png");
}

const { server, url } = await serve();
const browser = await chromium.launch();
try {
  const request = (route) => fixture("requests.json").requests
    .find(({ summary }) => summary.route === route).summary.id;
  const lazy = request("/orders");
  const joined = request("/orders/joined");

  await capture(browser, "dashboard", url, { live: true });
  await capture(browser, "dashboard-dark", url, { live: true, theme: "dark" });
  await capture(browser, "requests", url + "#/requests", { live: true });
  await capture(browser, "timeline", url + "#/requests/" + lazy, { live: true, height: 1030 });
  await capture(browser, "request-comparison", url + `#/requests/compare/${lazy}/${joined}`, { live: true });
  await capture(browser, "mobile", url, { live: true, width: 390, height: 680 });
  await capture(browser, "tests", url + "#/tests");
  const failed = fixture("report.json").tests.find((test) => test.violations.length > 0);
  await capture(browser, "n-plus-one", url + "#/test/" + encodeURIComponent(
    failed.module ? failed.module + ":" + failed.id : failed.id), { height: 845 });
  await capture(browser, "regressions", url + "#/regressions");
  await captureTerminal(browser, "terminal", "queryslope check report.json --baseline baseline.json",
    ["check", "report.json", "--baseline", "baseline.json"]);
} finally {
  await browser.close();
  server.kill();
  rmSync(work, { recursive: true });
}
