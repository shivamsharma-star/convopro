"use client";

import { useState } from "react";
import { Shield, Users, KeyRound, Coins, Trash2, UserPlus, RefreshCw, LogOut } from "lucide-react";
import { API_BASE_URL, FALLBACK_PACKS } from "@/lib/config";

interface AdminSession {
  userId: number;
  userUuid: string;
  convoId: string;
  fullName: string;
  role: string;
}

interface OverviewData {
  stats: {
    users: number;
    workspaces: number;
    admins: number;
    activeApiKeys: number;
    totalTokensRemaining: number;
    totalTokensUsed: number;
  };
  admins: Array<{
    adminId: number;
    userId: number;
    convoId: string;
    fullName: string;
    role: string;
  }>;
  apiKeys: Array<{
    id: number;
    keyPrefix: string;
    label: string;
    ownerUserId: number;
    workspaceId?: number;
    tokenBalance: number;
    totalUsedTokens: number;
    active: boolean;
  }>;
}

export default function AdminPanelPage() {
  const [convoId, setConvoId] = useState("");
  const [credential, setCredential] = useState("");
  const [session, setSession] = useState<AdminSession | null>(null);
  const [overview, setOverview] = useState<OverviewData | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);

  const [newAdminConvoId, setNewAdminConvoId] = useState("");
  const [selectedPack, setSelectedPack] = useState("starter");

  const adminHeaders = (s: AdminSession) => ({
    "Content-Type": "application/json",
    "X-Admin-User-Id": String(s.userId),
    "X-Admin-User-Uuid": s.userUuid,
  });

  async function loginAdmin(e: React.FormEvent) {
    e.preventDefault();
    setLoading(true);
    setError(null);
    setNotice(null);
    try {
      const payload: Record<string, string> = { convoId: convoId.trim() };
      if (credential.includes("@")) payload.email = credential.trim();
      else payload.userUuid = credential.trim();

      const res = await fetch(`${API_BASE_URL}/admin/verify`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(payload),
      });
      const data = await res.json();
      if (!res.ok) throw new Error(data.error || "Access denied.");
      const s: AdminSession = {
        userId: data.userId,
        userUuid: data.userUuid,
        convoId: data.convoId,
        fullName: data.fullName,
        role: data.role,
      };
      setSession(s);
      await fetchOverview(s);
    } catch (err: any) {
      setError(err.message);
    } finally {
      setLoading(false);
    }
  }

  async function fetchOverview(s: AdminSession) {
    setLoading(true);
    setError(null);
    try {
      const res = await fetch(`${API_BASE_URL}/admin/overview`, {
        headers: adminHeaders(s),
      });
      const data = await res.json();
      if (!res.ok) throw new Error(data.error || "Failed to load admin overview.");
      setOverview(data);
    } catch (err: any) {
      setError(err.message);
    } finally {
      setLoading(false);
    }
  }

  async function addAdmin() {
    if (!session || !newAdminConvoId.trim()) return;
    setLoading(true);
    setNotice(null);
    setError(null);
    try {
      const res = await fetch(`${API_BASE_URL}/admin/admins/add`, {
        method: "POST",
        headers: adminHeaders(session),
        body: JSON.stringify({ convoId: newAdminConvoId.trim(), role: "ADMIN" }),
      });
      const data = await res.json();
      if (!res.ok) throw new Error(data.error || "Could not add admin.");
      setNewAdminConvoId("");
      setNotice(`Added @${data.convoId} to Convo Admins.`);
      await fetchOverview(session);
    } catch (err: any) {
      setError(err.message);
    } finally {
      setLoading(false);
    }
  }

  async function removeAdmin(userId: number) {
    if (!session) return;
    setLoading(true);
    try {
      const res = await fetch(`${API_BASE_URL}/admin/admins/remove`, {
        method: "POST",
        headers: adminHeaders(session),
        body: JSON.stringify({ userId }),
      });
      const data = await res.json();
      if (!res.ok) throw new Error(data.error || "Could not remove admin.");
      setNotice("Admin removed.");
      await fetchOverview(session);
    } catch (err: any) {
      setError(err.message);
    } finally {
      setLoading(false);
    }
  }

  async function creditPack(keyId: number) {
    if (!session) return;
    setLoading(true);
    setNotice(null);
    try {
      const res = await fetch(`${API_BASE_URL}/admin/keys/credit`, {
        method: "POST",
        headers: adminHeaders(session),
        body: JSON.stringify({
          keyId,
          packId: selectedPack,
          paymentRef: `admin_${session.convoId}_${Date.now()}`,
        }),
      });
      const data = await res.json();
      if (!res.ok) throw new Error(data.error || "Credit failed.");
      setNotice(`Credited ${selectedPack.toUpperCase()} pack! New balance: ${data.tokenBalance}`);
      await fetchOverview(session);
    } catch (err: any) {
      setError(err.message);
    } finally {
      setLoading(false);
    }
  }

  async function revokeKey(keyId: number) {
    if (!session) return;
    setLoading(true);
    try {
      const res = await fetch(`${API_BASE_URL}/admin/keys/revoke`, {
        method: "POST",
        headers: adminHeaders(session),
        body: JSON.stringify({ keyId }),
      });
      if (!res.ok) throw new Error("Revoke failed.");
      setNotice("API key revoked.");
      await fetchOverview(session);
    } catch (err: any) {
      setError(err.message);
    } finally {
      setLoading(false);
    }
  }

  if (!session) {
    return (
      <div className="mx-auto max-w-md px-5 py-20">
        <div className="rounded-3xl border border-white/10 bg-obsidian-800/90 p-8 shadow-2xl">
          <div className="mb-5 flex h-12 w-12 items-center justify-center rounded-2xl bg-crimson-600/20 border border-crimson-500/40">
            <Shield className="h-6 w-6 text-rose-400" />
          </div>
          <h1 className="text-2xl font-black text-white">Convo Admin Panel</h1>
          <p className="mt-1.5 text-xs text-zinc-400">
            Restricted to verified admins listed in the database admin table.
          </p>

          <form onSubmit={loginAdmin} className="mt-6 space-y-4">
            <div>
              <label className="text-xs font-bold text-zinc-300">Convo ID</label>
              <input
                required
                value={convoId}
                onChange={(e) => setConvoId(e.target.value)}
                placeholder="your_convo_id"
                className="mt-1.5 w-full rounded-xl border border-white/15 bg-obsidian-900 px-3.5 py-2.5 text-sm text-white outline-none focus:border-crimson-500"
              />
            </div>
            <div>
              <label className="text-xs font-bold text-zinc-300">Account Email or User UUID</label>
              <input
                required
                type="password"
                value={credential}
                onChange={(e) => setCredential(e.target.value)}
                placeholder="Verified email or UUID"
                className="mt-1.5 w-full rounded-xl border border-white/15 bg-obsidian-900 px-3.5 py-2.5 text-sm text-white outline-none focus:border-crimson-500"
              />
            </div>

            {error && (
              <p className="rounded-xl bg-rose-500/15 px-3 py-2 text-xs font-bold text-rose-300">
                {error}
              </p>
            )}

            <button
              type="submit"
              disabled={loading}
              className="w-full rounded-xl bg-crimson-600 py-3 text-sm font-extrabold text-white hover:bg-crimson-500 transition disabled:opacity-50"
            >
              {loading ? "Verifying..." : "Sign In as Admin"}
            </button>
          </form>
        </div>
      </div>
    );
  }

  return (
    <div className="mx-auto max-w-6xl px-5 py-10 space-y-8">
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div>
          <span className="text-xs font-extrabold uppercase tracking-wider text-rose-400">
            Protected Admin Panel • {session.role}
          </span>
          <h1 className="mt-1 text-3xl font-black text-white">
            Welcome, {session.fullName} (@{session.convoId})
          </h1>
        </div>
        <div className="flex gap-2">
          <button
            onClick={() => fetchOverview(session)}
            className="inline-flex items-center gap-1.5 rounded-xl border border-white/15 bg-white/5 px-4 py-2 text-xs font-bold text-white hover:bg-white/10"
          >
            <RefreshCw className="h-3.5 w-3.5" /> Refresh
          </button>
          <button
            onClick={() => {
              setSession(null);
              setOverview(null);
            }}
            className="inline-flex items-center gap-1.5 rounded-xl bg-rose-500/15 px-4 py-2 text-xs font-bold text-rose-300 hover:bg-rose-500/25"
          >
            <LogOut className="h-3.5 w-3.5" /> Logout
          </button>
        </div>
      </div>

      {error && <p className="rounded-xl bg-rose-500/15 px-4 py-2.5 text-xs font-bold text-rose-300">{error}</p>}
      {notice && <p className="rounded-xl bg-emerald-500/15 px-4 py-2.5 text-xs font-bold text-emerald-300">{notice}</p>}

      {overview && (
        <>
          <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
            {[
              { label: "Users", val: overview.stats.users, icon: <Users className="h-4 w-4 text-rose-400" /> },
              { label: "Workspaces", val: overview.stats.workspaces, icon: <Shield className="h-4 w-4 text-teal-400" /> },
              { label: "Active API Keys", val: overview.stats.activeApiKeys, icon: <KeyRound className="h-4 w-4 text-indigo-400" /> },
              { label: "Tokens Remaining", val: overview.stats.totalTokensRemaining.toLocaleString("en-IN"), icon: <Coins className="h-4 w-4 text-amber-400" /> },
            ].map((s) => (
              <div key={s.label} className="rounded-2xl border border-white/10 bg-obsidian-800/80 p-5">
                <div className="flex items-center gap-2 text-xs font-bold text-zinc-400">
                  {s.icon} {s.label}
                </div>
                <p className="mt-2 text-2xl font-black text-white">{s.val}</p>
              </div>
            ))}
          </div>

          {/* ADMIN TABLE */}
          <section className="rounded-3xl border border-white/10 bg-obsidian-800/80 p-6 space-y-4">
            <h2 className="text-xl font-black text-white">Convo Admins (`convo_admins`)</h2>
            <div className="flex flex-wrap gap-2">
              <input
                value={newAdminConvoId}
                onChange={(e) => setNewAdminConvoId(e.target.value)}
                placeholder="Convo ID to promote..."
                className="rounded-xl border border-white/15 bg-obsidian-900 px-3.5 py-2 text-sm text-white outline-none focus:border-crimson-500"
              />
              <button
                onClick={addAdmin}
                className="inline-flex items-center gap-1.5 rounded-xl bg-crimson-600 px-4 py-2 text-xs font-extrabold text-white hover:bg-crimson-500"
              >
                <UserPlus className="h-3.5 w-3.5" /> Add Admin
              </button>
            </div>
            <div className="space-y-2">
              {overview.admins.map((a) => (
                <div key={a.adminId} className="flex items-center justify-between rounded-xl border border-white/10 bg-obsidian-900/70 px-4 py-3 text-sm">
                  <div>
                    <span className="font-bold text-white">{a.fullName || a.convoId}</span>
                    <span className="ml-2 text-xs text-zinc-400">@{a.convoId} (userId #{a.userId})</span>
                    <span className="ml-2 rounded-full bg-crimson-500/20 px-2 py-0.5 text-[10px] font-bold text-rose-300">{a.role}</span>
                  </div>
                  <button
                    onClick={() => removeAdmin(a.userId)}
                    className="rounded-lg bg-rose-500/15 p-1.5 text-rose-300 hover:bg-rose-500/30"
                    title="Remove admin"
                  >
                    <Trash2 className="h-4 w-4" />
                  </button>
                </div>
              ))}
            </div>
          </section>

          {/* API KEYS & TOKEN CREDITS */}
          <section className="rounded-3xl border border-white/10 bg-obsidian-800/80 p-6 space-y-4">
            <div className="flex flex-wrap items-center justify-between gap-3">
              <h2 className="text-xl font-black text-white">API Keys &amp; Token Top-Ups</h2>
              <select
                value={selectedPack}
                onChange={(e) => setSelectedPack(e.target.value)}
                className="rounded-xl border border-white/15 bg-obsidian-900 px-3 py-1.5 text-xs font-bold text-white"
              >
                {FALLBACK_PACKS.map((p) => (
                  <option key={p.id} value={p.id}>
                    {p.name} (+{p.tokens.toLocaleString("en-IN")})
                  </option>
                ))}
              </select>
            </div>
            <div className="space-y-2.5">
              {overview.apiKeys.length === 0 ? (
                <p className="text-xs text-zinc-400">No developer API keys created yet.</p>
              ) : (
                overview.apiKeys.map((k) => (
                  <div key={k.id} className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-white/10 bg-obsidian-900/70 px-4 py-3">
                    <div>
                      <span className="font-bold text-white">{k.label}</span>
                      <span className="ml-2 font-mono text-xs text-zinc-400">{k.keyPrefix}</span>
                      <span className={`ml-2 rounded-full px-2 py-0.5 text-[10px] font-bold ${k.active ? "bg-emerald-500/20 text-emerald-300" : "bg-zinc-700 text-zinc-300"}`}>
                        {k.active ? "Active" : "Revoked"}
                      </span>
                    </div>
                    <div className="flex items-center gap-2 text-xs">
                      <span className="font-extrabold text-amber-300">{k.tokenBalance.toLocaleString("en-IN")} left</span>
                      <span className="text-zinc-500">({k.totalUsedTokens} used)</span>
                      {k.active && (
                        <>
                          <button
                            onClick={() => creditPack(k.id)}
                            className="rounded-lg bg-teal-600/25 border border-teal-500/40 px-2.5 py-1 font-bold text-teal-200 hover:bg-teal-600/40"
                          >
                            Credit Pack
                          </button>
                          <button
                            onClick={() => revokeKey(k.id)}
                            className="rounded-lg bg-rose-500/15 p-1.5 text-rose-300 hover:bg-rose-500/30"
                          >
                            <Trash2 className="h-3.5 w-3.5" />
                          </button>
                        </>
                      )}
                    </div>
                  </div>
                ))
              )}
            </div>
          </section>
        </>
      )}
    </div>
  );
}
