export interface Env {
  RELAY_HUB: DurableObjectNamespace;
  CHATGPT_API_KEY: string;
  DEVICE_TOKEN: string;
}

function json(data: unknown, status = 200): Response {
  return new Response(JSON.stringify(data), {
    status,
    headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store" }
  });
}

function authorized(request: Request, expected: string): boolean {
  const supplied = request.headers.get("authorization") || "";
  const prefix = "Bearer ";
  if (!supplied.startsWith(prefix) || !expected) return false;
  const a = supplied.slice(prefix.length);
  if (a.length !== expected.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) diff |= a.charCodeAt(i) ^ expected.charCodeAt(i);
  return diff === 0;
}

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    const url = new URL(request.url);

    // Proxy signed APK downloads through the Worker for older Android trust stores.
    const updateMatch = url.pathname.match(/^\\/updates\\/tvagent\\/v(\\d+\\.\\d+\\.\\d+)\\.apk$/);
    if (updateMatch && request.method === "GET") {
      const version = updateMatch[1];
      const upstream = await fetch(
        `https://github.com/jonagavilan06-tech/-JG-TV-Bridge/releases/download/tvagent-v${version}/jg-tv-bridge-tvagent-v${version}.apk`,
        { redirect: "follow", headers: { "User-Agent": "JG-TV-Bridge-Update-Proxy" } }
      );
      if (!upstream.ok || !upstream.body) {
        return json({ error: "update_asset_unavailable", upstream_status: upstream.status }, 502);
      }
      return new Response(upstream.body, {
        status: 200,
        headers: {
          "content-type": "application/vnd.android.package-archive",
          "content-disposition": `attachment; filename="jg-tv-bridge-tvagent-v${version}.apk"`,
          "cache-control": "public, max-age=300",
          "x-content-type-options": "nosniff"
        }
      });
    }

    if (url.pathname === "/health" && request.method === "GET") {
      return json({ service: "JG TV Bridge Relay", status: "online", version: "0.1.0" });
    }

    if (url.pathname === "/device/ws" && request.method === "GET") {
      if (!authorized(request, env.DEVICE_TOKEN)) return json({ error: "unauthorized" }, 401);
      if (request.headers.get("Upgrade")?.toLowerCase() !== "websocket") {
        return json({ error: "websocket_upgrade_required" }, 426);
      }
      const id = env.RELAY_HUB.idFromName("primary-tv");
      return env.RELAY_HUB.get(id).fetch(new Request("https://relay.internal/connect", request));
    }

    if (url.pathname === "/v1/status" && request.method === "GET") {
      if (!authorized(request, env.CHATGPT_API_KEY)) return json({ error: "unauthorized" }, 401);
      const id = env.RELAY_HUB.idFromName("primary-tv");
      return env.RELAY_HUB.get(id).fetch("https://relay.internal/status");
    }

    if (url.pathname === "/v1/command" && request.method === "POST") {
      if (!authorized(request, env.CHATGPT_API_KEY)) return json({ error: "unauthorized" }, 401);
      let body: { action?: string; parameters?: Record<string, unknown> };
      try {
        body = await request.json() as typeof body;
      } catch {
        return json({ error: "invalid_json" }, 400);
      }
      const allowedActions = ["tv_status", "volume_get", "volume_up", "volume_down", "volume_set", "open_app"];
      if (!body.action || !allowedActions.includes(body.action)) {
        return json({ error: "unsupported_action", allowed_actions: allowedActions }, 400);
      }
      const parameters = body.parameters || {};
      if (body.action === "volume_set") {
        const value = parameters.value;
        if (typeof value !== "number" || !Number.isInteger(value) || value < 0 || value > 100) {
          return json({ error: "invalid_volume", message: "value must be an integer from 0 to 100" }, 400);
        }
      }
      if (body.action === "open_app") {
        const app = parameters.app;
        const allowedApps = ["youtube", "youtube_mobile", "netflix", "prime_video", "disney_plus"];
        if (typeof app !== "string" || !allowedApps.includes(app)) {
          return json({ error: "app_not_allowed", allowed_apps: allowedApps }, 400);
        }
      }
      const id = env.RELAY_HUB.idFromName("primary-tv");
      return env.RELAY_HUB.get(id).fetch("https://relay.internal/dispatch", {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({ action: body.action, parameters: body.parameters || {} })
      });
    }

    return json({ error: "not_found" }, 404);
  }
};

export class RelayHub {
  private readonly state: DurableObjectState;
  private pending = new Map<string, { resolve: (value: Response) => void; timer: ReturnType<typeof setTimeout> }>();

  constructor(state: DurableObjectState, _env: Env) {
    this.state = state;
  }

  async fetch(request: Request): Promise<Response> {
    const url = new URL(request.url);

    if (url.pathname === "/connect") {
      if (request.headers.get("Upgrade")?.toLowerCase() !== "websocket") {
        return json({ error: "websocket_upgrade_required" }, 426);
      }
      const pair = new WebSocketPair();
      const client = pair[0];
      const server = pair[1];
      this.state.acceptWebSocket(server);
      server.send(JSON.stringify({ type: "connected", service: "JG TV Bridge Relay" }));
      return new Response(null, { status: 101, webSocket: client });
    }

    if (url.pathname === "/status") {
      return json({ connected: this.state.getWebSockets().length > 0 });
    }

    if (url.pathname === "/dispatch" && request.method === "POST") {
      const sockets = this.state.getWebSockets();
      if (sockets.length === 0) return json({ error: "mobile_offline" }, 503);
      const input = await request.json() as { action: string; parameters: Record<string, unknown> };
      const id = crypto.randomUUID();
      return await new Promise<Response>((resolve) => {
        const timer = setTimeout(() => {
          this.pending.delete(id);
          resolve(json({ error: "device_timeout" }, 504));
        }, 20000);
        this.pending.set(id, { resolve, timer });
        try {
          sockets[0].send(JSON.stringify({
            type: "command",
            id,
            action: input.action,
            parameters: input.parameters || {}
          }));
        } catch {
          clearTimeout(timer);
          this.pending.delete(id);
          resolve(json({ error: "device_send_failed" }, 503));
        }
      });
    }

    return json({ error: "not_found" }, 404);
  }

  async webSocketMessage(_socket: WebSocket, message: string | ArrayBuffer): Promise<void> {
    let data: { type?: string; id?: string; ok?: boolean; result?: unknown; error?: string };
    try {
      data = JSON.parse(typeof message === "string" ? message : new TextDecoder().decode(message));
    } catch {
      return;
    }
    if (data.type !== "result" || !data.id) return;
    const item = this.pending.get(data.id);
    if (!item) return;
    clearTimeout(item.timer);
    this.pending.delete(data.id);
    item.resolve(json(data.ok ? { ok: true, result: data.result ?? null } : {
      ok: false, error: data.error || "device_command_failed"
    }, data.ok ? 200 : 502));
  }

  async webSocketClose(socket: WebSocket): Promise<void> {
    try { socket.close(); } catch { /* already closed */ }
  }

  async webSocketError(_socket: WebSocket): Promise<void> {
    // A later device reconnect establishes a new WebSocket.
  }
}
