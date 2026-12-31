/**
 * Official Zero-Dependency Node.js SDK for Convo API
 * Works in Node.js 18+, Next.js Server Actions/Routes, Express, Fastify, Bun, Deno, and Edge runtimes.
 */

class ConvoApiError extends Error {
  /**
   * @param {string} message
   * @param {number} statusCode
   * @param {unknown} [details]
   */
  constructor(message, statusCode, details) {
    super(message);
    this.name = "ConvoApiError";
    this.statusCode = statusCode;
    this.details = details;
  }
}

class ConvoClient {
  /**
   * @param {{ apiKey?: string, baseUrl?: string, timeoutMs?: number }} options
   */
  constructor(options = {}) {
    this.apiKey = options.apiKey || "";
    this.baseUrl = (options.baseUrl || "https://convopro.softmax.in").replace(/\/+$/, "");
    this.timeoutMs = options.timeoutMs || 15000;

    /** Direct User A <-> User B Messaging API (1 token / message) */
    this.messages = {
      send: (params) => this._request("POST", "/api/v1/messages/send", params),
    };

    /** Org Workspace Chat, Transactional Messaging & Map Directory API */
    this.workspaces = {
      /** Visitor / Website -> Org Workspace inbox (1 token / message) */
      sendMessage: (params) =>
        this._request("POST", "/api/v1/workspaces/message", {
          ...params,
          direction: "to_workspace",
        }),

      /** Org Workspace -> Any User Convo ID (email-style transactional message, 1 token / message) */
      replyAsWorkspace: (params) =>
        this._request("POST", "/api/v1/workspaces/message", {
          ...params,
          direction: "from_workspace",
        }),

      /** Free public workspace directory & map proximity search (0 tokens) */
      search: (params = {}) => {
        const qs = new URLSearchParams();
        if (params.keyword) qs.set("keyword", String(params.keyword));
        if (params.lat !== undefined) qs.set("lat", String(params.lat));
        if (params.lng !== undefined) qs.set("lng", String(params.lng));
        if (params.maxKm !== undefined) qs.set("maxKm", String(params.maxKm));
        const suffix = qs.toString() ? `?${qs.toString()}` : "";
        return this._request("GET", `/api/v1/workspaces/search${suffix}`);
      },
    };

    /** Real-time WebRTC Voice & Video Call Initiation & Signaling API (exact same WS protocol) */
    this.calls = {
      initiate: (params) => this._request("POST", "/api/v1/calls/initiate", params),
      signal: (action, payload) =>
        this._request("POST", "/api/v1/calls/signal", { action, payload }),
    };

    /** Short-lived WebSocket Ticket for live Guest / Convo-ID Chat & Audio/Video Calls from any Website */
    this.realtime = {
      createWsTicket: (params = {}) => this._request("POST", "/api/v1/ws-ticket", params),
    };

    /** Token Balance, Consumption & Transaction History (0 tokens) */
    this.usage = {
      getBalance: () => this._request("GET", "/api/v1/usage"),
    };
  }

  /**
   * @param {"GET"|"POST"} method
   * @param {string} path
   * @param {Record<string, any>} [body]
   */
  async _request(method, path, body) {
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), this.timeoutMs);

    const headers = {
      Accept: "application/json",
    };
    if (this.apiKey) {
      headers.Authorization = `Bearer ${this.apiKey}`;
    }
    if (body !== undefined) {
      headers["Content-Type"] = "application/json";
    }

    try {
      const res = await fetch(`${this.baseUrl}${path}`, {
        method,
        headers,
        body: body !== undefined ? JSON.stringify(body) : undefined,
        signal: controller.signal,
      });

      const rawText = await res.text();
      let data = null;
      try {
        data = rawText ? JSON.parse(rawText) : null;
      } catch {
        data = { raw: rawText };
      }

      if (!res.ok) {
        const msg =
          (data && (data.error || data.message)) ||
          `Convo API request failed with HTTP ${res.status}`;
        throw new ConvoApiError(msg, res.status, data);
      }

      return data;
    } finally {
      clearTimeout(timer);
    }
  }
}

module.exports = { ConvoClient, ConvoApiError };
module.exports.default = ConvoClient;
