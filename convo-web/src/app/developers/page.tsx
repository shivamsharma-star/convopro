"use client";

import { useState, useEffect } from "react";
import { KeyRound, Copy, Trash2, Zap, Play, CheckCircle2, Coins } from "lucide-react";
import { API_BASE_URL, FALLBACK_PACKS, type TokenPack } from "@/lib/config";

interface ApiKeyItem {
  id: number;
  keyPrefix: string;
  label: string;
  workspaceId?: number;
  tokenBalance: number;
  totalUsedTokens: number;
  active: boolean;
  createdAt?: string;
}

export default function DevelopersPage() {
  const [ownerConvoId, setOwnerConvoId] = useState("");
  const [label, setLabel] = useState("My Website Integration");
  const [workspaceId, setWorkspaceId] = useState("");
  const [keys, setKeys] = useState<ApiKeyItem[]>([]);
  const [packs, setPacks] = useState<TokenPack[]>(FALLBACK_PACKS);
  const [newRawKey, setNewRawKey] = useState<string | null>(null);
  const [status, setStatus] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  // Playground state
  const [playKey, setPlayKey] = useState("");
  const [playMode, setPlayMode] = useState<"direct" | "ws_guest" | "ws_out" | "ws_ticket" | "usage">("ws_guest");
  const [playTarget, setPlayTarget] = useState("");
  const [playGuestName, setPlayGuestName] = useState("Rahul");
  const [playText, setPlayText] = useState("Hello from our website via Convo API!");
  const [playOutput, setPlayOutput] = useState<string>("");

  useEffect(() => {
    fetch(`${API_BASE_URL}/developer/packs`)
      .then((r) => (r.ok ? r.json() : null))
      .then((data) => {
        if (Array.isArray(data) && data.length > 0) setPacks(data);
      })
      .catch(() => {});
  }, []);

  async function loadKeys() {
    if (!ownerConvoId.trim()) return;
    setBusy(true);
    setStatus(null);
    try {
      const res = await fetch(
        `${API_BASE_URL}/developer/keys?ownerConvoId=${encodeURIComponent(ownerConvoId.trim())}`
      );
      if (!res.ok) throw new Error(`HTTP ${res.status}`);
      const data = await res.json();
      setKeys(Array.isArray(data) ? data : []);
      setStatus(`Loaded ${Array.isArray(data) ? data.length : 0} API key(s).`);
    } catch (e: any) {
      setStatus(`Could not reach backend (${e.message}). Deploy latest Spring Boot backend to enable live keys.`);
    } finally {
      setBusy(false);
    }
  }

  async function createKey() {
    if (!ownerConvoId.trim()) {
      setStatus("Enter your Convo ID (@username) first.");
      return;
    }
    setBusy(true);
    setNewRawKey(null);
    setStatus(null);
    try {
      const res = await fetch(`${API_BASE_URL}/developer/keys/create`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          ownerConvoId: ownerConvoId.trim(),
          label: label.trim() || "Production Key",
          workspaceId: workspaceId ? Number(workspaceId) : undefined,
        }),
      });
      const data = await res.json();
      if (!res.ok) throw new Error(data.error || `HTTP ${res.status}`);
      setNewRawKey(data.apiKey);
      setPlayKey(data.apiKey);
      setStatus("API key created with 100 free trial tokens! Copy it now — it is shown only once.");
      await loadKeys();
    } catch (e: any) {
      setStatus(`Create failed: ${e.message}`);
    } finally {
      setBusy(false);
    }
  }

  async function revokeKey(keyId: number) {
    setBusy(true);
    try {
      const res = await fetch(`${API_BASE_URL}/developer/keys/revoke`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ keyId, ownerConvoId: ownerConvoId.trim() }),
      });
      if (!res.ok) throw new Error(`HTTP ${res.status}`);
      await loadKeys();
    } catch (e: any) {
      setStatus(`Revoke failed: ${e.message}`);
    } finally {
      setBusy(false);
    }
  }

  async function runPlayground() {
    if (!playKey.trim()) {
      setPlayOutput("Paste your ck_live_... API key first.");
      return;
    }
    setPlayOutput("Calling API...");
    try {
      let res: Response;
      const headers = {
        Authorization: `Bearer ${playKey.trim()}`,
        "Content-Type": "application/json",
      };
      if (playMode === "usage") {
        res = await fetch(`${API_BASE_URL}/api/v1/usage`, { headers });
      } else if (playMode === "ws_ticket") {
        res = await fetch(`${API_BASE_URL}/api/v1/ws-ticket`, {
          method: "POST",
          headers,
          body: JSON.stringify({
            workspaceCode: playTarget.trim(),
            guestName: playGuestName.trim() || "Visitor",
          }),
        });
      } else if (playMode === "direct") {
        res = await fetch(`${API_BASE_URL}/api/v1/messages/send`, {
          method: "POST",
          headers,
          body: JSON.stringify({
            fromConvoId: ownerConvoId.trim() || undefined,
            toConvoId: playTarget.trim(),
            text: playText,
          }),
        });
      } else {
        res = await fetch(`${API_BASE_URL}/api/v1/workspaces/message`, {
          method: "POST",
          headers,
          body: JSON.stringify({
            workspaceCode: playTarget.trim(),
            direction: playMode === "ws_out" ? "from_workspace" : "to_workspace",
            guestName: playMode === "ws_guest" ? (playGuestName.trim() || "Visitor") : undefined,
            text: playText,
          }),
        });
      }
      const data = await res.json();
      setPlayOutput(JSON.stringify({ status: res.status, ...data }, null, 2));
    } catch (e: any) {
      setPlayOutput(`Request error: ${e.message}`);
    }
  }

  return (
    <div className="mx-auto max-w-6xl px-5 py-12 space-y-10">
      <div>
        <span className="text-xs font-extrabold uppercase tracking-wider text-rose-400">
          Convo Developer Console
        </span>
        <h1 className="mt-2 text-3xl sm:text-4xl font-black text-white">
          Manage API Keys &amp; Token Packs
        </h1>
        <p className="mt-2 text-sm text-zinc-400">
          Generate <code className="text-rose-300">ck_live_...</code> keys to connect
          websites, gaming platforms, and servers with Convo messaging, calling &amp; workspaces.
        </p>
      </div>

      {/* CREATE / LOAD KEYS */}
      <section className="rounded-3xl border border-white/10 bg-obsidian-800/80 p-6 sm:p-8 space-y-5">
        <div className="grid gap-4 sm:grid-cols-3">
          <div>
            <label className="text-xs font-bold text-zinc-300">Your Convo ID (@username)</label>
            <input
              value={ownerConvoId}
              onChange={(e) => setOwnerConvoId(e.target.value)}
              placeholder="e.g. shivam"
              className="mt-1.5 w-full rounded-xl border border-white/15 bg-obsidian-900 px-3.5 py-2.5 text-sm text-white outline-none focus:border-crimson-500"
            />
          </div>
          <div>
            <label className="text-xs font-bold text-zinc-300">Key Label</label>
            <input
              value={label}
              onChange={(e) => setLabel(e.target.value)}
              placeholder="Website Widget / Game Server"
              className="mt-1.5 w-full rounded-xl border border-white/15 bg-obsidian-900 px-3.5 py-2.5 text-sm text-white outline-none focus:border-crimson-500"
            />
          </div>
          <div>
            <label className="text-xs font-bold text-zinc-300">Default Workspace ID (Optional)</label>
            <input
              value={workspaceId}
              onChange={(e) => setWorkspaceId(e.target.value)}
              placeholder="e.g. 12"
              className="mt-1.5 w-full rounded-xl border border-white/15 bg-obsidian-900 px-3.5 py-2.5 text-sm text-white outline-none focus:border-crimson-500"
            />
          </div>
        </div>

        <div className="flex flex-wrap gap-3">
          <button
            onClick={createKey}
            disabled={busy}
            className="inline-flex items-center gap-2 rounded-xl bg-crimson-600 px-5 py-2.5 text-sm font-extrabold text-white hover:bg-crimson-500 transition disabled:opacity-50"
          >
            <KeyRound className="h-4 w-4" /> Create API Key (+100 trial tokens)
          </button>
          <button
            onClick={loadKeys}
            disabled={busy}
            className="rounded-xl border border-white/15 bg-white/5 px-5 py-2.5 text-sm font-bold text-zinc-200 hover:bg-white/10 transition"
          >
            Load Existing Keys
          </button>
        </div>

        {status && (
          <p className="rounded-xl border border-white/10 bg-white/5 px-4 py-2.5 text-xs font-semibold text-zinc-200">
            {status}
          </p>
        )}

        {newRawKey && (
          <div className="rounded-2xl border border-emerald-500/40 bg-emerald-500/10 p-4">
            <div className="flex items-center gap-2 text-xs font-extrabold uppercase text-emerald-300">
              <CheckCircle2 className="h-4 w-4" /> Copy your secret key (shown once!)
            </div>
            <div className="mt-2 flex items-center gap-2">
              <code className="flex-1 overflow-x-auto rounded-lg bg-black/40 px-3 py-2 text-sm text-emerald-200">
                {newRawKey}
              </code>
              <button
                onClick={() => navigator.clipboard.writeText(newRawKey)}
                className="rounded-lg bg-emerald-600 px-3 py-2 text-xs font-bold text-white hover:bg-emerald-500"
              >
                <Copy className="h-4 w-4" />
              </button>
            </div>
          </div>
        )}

        {keys.length > 0 && (
          <div className="space-y-3 pt-2">
            {keys.map((k) => (
              <div
                key={k.id}
                className="flex flex-wrap items-center justify-between gap-4 rounded-2xl border border-white/10 bg-obsidian-900/90 p-4"
              >
                <div>
                  <div className="flex items-center gap-2">
                    <span className="font-extrabold text-white">{k.label}</span>
                    <span
                      className={`rounded-full px-2 py-0.5 text-[10px] font-black uppercase ${
                        k.active
                          ? "bg-emerald-500/20 text-emerald-300"
                          : "bg-zinc-700 text-zinc-300"
                      }`}
                    >
                      {k.active ? "Active" : "Revoked"}
                    </span>
                  </div>
                  <p className="mt-1 text-xs font-mono text-zinc-400">{k.keyPrefix}</p>
                </div>

                <div className="flex flex-wrap items-center gap-3">
                  <div className="flex items-center gap-1.5 rounded-xl bg-amber-500/10 px-3 py-1.5 text-xs font-extrabold text-amber-300">
                    <Coins className="h-3.5 w-3.5" />
                    {k.tokenBalance.toLocaleString("en-IN")} tokens
                  </div>
                  <span className="text-xs text-zinc-500">
                    Used: {k.totalUsedTokens.toLocaleString("en-IN")}
                  </span>
                  {k.active && (
                    <button
                      onClick={() => revokeKey(k.id)}
                      className="rounded-lg bg-rose-500/15 p-2 text-rose-300 hover:bg-rose-500/30"
                      title="Revoke key"
                    >
                      <Trash2 className="h-4 w-4" />
                    </button>
                  )}
                </div>
              </div>
            ))}
          </div>
        )}
      </section>

      {/* TOKEN PACKS */}
      <section className="space-y-4">
        <h2 className="text-2xl font-black text-white">Prepaid Token Packs</h2>
        <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
          {packs.map((p) => (
            <div
              key={p.id}
              className="rounded-2xl border border-white/10 bg-obsidian-800/80 p-5"
            >
              <div className="flex items-center justify-between">
                <h3 className="font-extrabold text-white">{p.name}</h3>
                <Zap className="h-4 w-4 text-rose-400" />
              </div>
              <p className="mt-3 text-2xl font-black text-white">
                ₹{p.priceInr.toLocaleString("en-IN")}
              </p>
              <p className="text-xs font-bold text-rose-300">
                {p.tokens.toLocaleString("en-IN")} tokens
              </p>
              <p className="mt-2 text-xs text-zinc-400">{p.description}</p>
            </div>
          ))}
        </div>
      </section>

      {/* INTERACTIVE PLAYGROUND */}
      <section className="rounded-3xl border border-white/10 bg-obsidian-800/80 p-6 sm:p-8 space-y-4">
        <h2 className="text-2xl font-black text-white">Live API Playground</h2>
        <div className="grid gap-4 sm:grid-cols-2">
          <input
            value={playKey}
            onChange={(e) => setPlayKey(e.target.value)}
            placeholder="Bearer API Key (ck_live_...)"
            className="rounded-xl border border-white/15 bg-obsidian-900 px-3.5 py-2.5 text-sm text-white outline-none focus:border-crimson-500"
          />
          <select
            value={playMode}
            onChange={(e) => setPlayMode(e.target.value as any)}
            className="rounded-xl border border-white/15 bg-obsidian-900 px-3.5 py-2.5 text-sm text-white outline-none"
          >
            <option value="ws_guest">POST /api/v1/workspaces/message (Website Guest → Workspace)</option>
            <option value="ws_out">POST /api/v1/workspaces/message (Workspace → User)</option>
            <option value="ws_ticket">POST /api/v1/ws-ticket (Live WS Ticket for Chat &amp; Audio/Video Call)</option>
            <option value="direct">POST /api/v1/messages/send (User A → User B)</option>
            <option value="usage">GET /api/v1/usage (Check Token Balance)</option>
          </select>
        </div>

        {playMode !== "usage" && (
          <div className="grid gap-4 sm:grid-cols-3">
            <input
              value={playTarget}
              onChange={(e) => setPlayTarget(e.target.value)}
              placeholder={
                playMode === "direct" ? "Target Convo ID (toConvoId)" : "Workspace Code (e.g. ACME-STORE)"
              }
              className="rounded-xl border border-white/15 bg-obsidian-900 px-3.5 py-2.5 text-sm text-white outline-none focus:border-crimson-500"
            />
            {(playMode === "ws_guest" || playMode === "ws_ticket") && (
              <input
                value={playGuestName}
                onChange={(e) => setPlayGuestName(e.target.value)}
                placeholder="Guest name (no Convo account needed)"
                className="rounded-xl border border-white/15 bg-obsidian-900 px-3.5 py-2.5 text-sm text-white outline-none focus:border-crimson-500"
              />
            )}
            {playMode !== "ws_ticket" && (
              <input
                value={playText}
                onChange={(e) => setPlayText(e.target.value)}
                placeholder="Message text..."
                className="rounded-xl border border-white/15 bg-obsidian-900 px-3.5 py-2.5 text-sm text-white outline-none focus:border-crimson-500"
              />
            )}
          </div>
        )}

        <button
          onClick={runPlayground}
          className="inline-flex items-center gap-2 rounded-xl bg-emerald-600 px-5 py-2.5 text-sm font-extrabold text-white hover:bg-emerald-500 transition"
        >
          <Play className="h-4 w-4" /> Send Test Request
        </button>

        {playOutput && (
          <pre className="overflow-x-auto rounded-2xl border border-white/10 bg-[#060506] p-4 text-xs text-emerald-200">
            {playOutput}
          </pre>
        )}
      </section>
    </div>
  );
}
