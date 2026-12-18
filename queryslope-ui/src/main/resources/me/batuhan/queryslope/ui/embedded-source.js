/** Reads the data of a saved report. Both sources have the same members. */
const source = {
  live: false,

  async load() {
    return JSON.parse(document.getElementById("queryslope-data").textContent);
  },
};
