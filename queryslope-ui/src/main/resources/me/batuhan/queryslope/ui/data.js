"use strict";

/**
 * Provides the data of the interface. The views do not know where it comes from, so other sources can replace
 * this one.
 */
const embeddedSource = {
  async load() {
    const element = document.getElementById("queryslope-data");
    const data = JSON.parse(element.textContent);
    return { report: data.report, comparison: data.comparison || null };
  },
};
