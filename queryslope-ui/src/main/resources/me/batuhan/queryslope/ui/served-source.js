/** Loads the data from the local server. Both sources have the same members. */
const source = {
  live: true,

  async load() {
    return this.get("api/dashboard");
  },

  async requests() {
    return this.get("api/requests");
  },

  async request(id) {
    return this.get("api/requests/" + encodeURIComponent(id));
  },

  async clearRequests() {
    await this.send("api/requests", { method: "DELETE", headers: { "X-QuerySlope": "clear" } });
  },

  /** Calls back after every change and whenever the connection is established or lost. */
  subscribe(onChange, onConnection) {
    const events = new EventSource("api/events");
    events.addEventListener("open", () => onConnection(true));
    events.addEventListener("message", onChange);
    events.addEventListener("error", () => {
      onConnection(false);
      // The browser reconnects after a lost connection, but gives up after an error response.
      if (events.readyState === EventSource.CLOSED) {
        window.setTimeout(() => this.subscribe(onChange, onConnection), 5000);
      }
    });
  },

  async get(path) {
    const response = await this.send(path, {});
    return response.json();
  },

  async send(path, options) {
    const response = await fetch(path, options);
    if (!response.ok) {
      throw new Error(await response.text());
    }
    return response;
  },
};
