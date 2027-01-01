"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import {
  Activity,
  Ban,
  CheckCircle2,
  Clock,
  Coins,
  Database,
  Flag,
  KeyRound,
  LogOut,
  Pause,
  Play,
  RefreshCw,
  Search,
  Shield,
  Trash2,
  UserPlus,
  Users,
  Wifi,
} from "lucide-react";
import { API_BASE_URL, FALLBACK_PACKS } from "@/lib/config";
import { GoogleSignInButton, useGoogleAuth } from "@/components/GoogleAuthContext";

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
    groups?: number;
    admins: number;
    openReports?: number;
    onlineWs?: number;
    tempMessages?: number;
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

interface LiveData {
  timestamp: string;
  onlineForeground: number;
  onlineBackground: number;
  totalSessions: number;
  sessions: Array<{
    userId: number;
    mode: string;
    sessionId: string;
    convoId: string;
    fullName: string;
    status: string;
    email: string;
  }>;
  tempMessagesCount: number;
  groupTempDeliveriesCount: number;
  tempByAction: Record<string, number>;
  tempSample: Array<{
    id: number;
    eventId: string;
    action: string;
    senderId: number;
    receiverId: number;
    groupId?: number;
    retryCount: number;
    createdAt?: string;
  }>;
  usersActive: number;
  usersPending: number;
  usersBanned: number;
  totalUsers: number;
  totalGroups: number;
  totalWorkspaces: number;
  openReports: number;
  memoryUsedMb: number;
  memoryMaxMb: number;
  uptimeSeconds: number;
}

interface AdminUserRow {
  id: number;
  convoId: string;
  fullName: string;
  email: string;
  status: string;
  isVerified: boolean;
  hasHiddenPassword: boolean;
  online: boolean;
  lastSeenAt?: string;
}

interface ReportRow {
  id: number;
  reporterId: number;
  reporterName: string;
  reportedUserId: number;
  reportedUserName: string;
  reportedUserStatus: string;
  groupId?: number;
  workspaceId?: number;
  reason: string;
  note: string;
  recentMessages: Array<{
    messageId?: string;
    senderId?: number;
    senderName?: string;
    text?: string;
    timestamp?: string;
  }>;
  status: string;
  adminAction: string;
  adminNote?: string;
  createdAt?: string;
  resolvedAt?: string;
}

interface GraphPoint {
  time: string;
  online: number;
  bg: number;
  temp: number;
}

type AdminTab = "live" | "reports" | "users" | "admins";

export default function AdminPanelPage() {
  const { user: gUser, isAdmin, hasHiddenPassword, checkingAdmin, signOut } = useGoogleAuth();
  const [secretPassword, setSecretPassword] = useState("");
  const [session, setSession] = useState<AdminSession | null>(null);
  const [tab, setTab] = useState<AdminTab>("live");

  const [overview, setOverview] = useState<OverviewData | null>(null);
  const [live, setLive] = useState<LiveData | null>(null);
  const [history, setHistory] = useState<GraphPoint[]>([]);
  const [autoRefresh, setAutoRefresh] = useState(true);

  const [users, setUsers] = useState<AdminUserRow[]>([]);
  const [userSearch, setUserSearch] = useState("");
  const [reports, setReports] = useState<ReportRow[]>([]);
  const [reportNotes, setReportNotes] = useState<Record<number, string>>({});

  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);

  const [newAdminConvoId, setNewAdminConvoId] = useState("");
  const [selectedPack, setSelectedPack] = useState("starter");
  const pollRef = useRef<ReturnType<typeof setInterval> | null>(null);

  const adminHeaders = useCallback(
    (s: AdminSession) => ({
      "Content-Type": "application/json",
      "X-Admin-User-Id": String(s.userId),
      "X-Admin-User-Uuid": s.userUuid,
    }),
    []
  );

  const fetchOverview = useCallback(
    async (s: AdminSession) => {
      try {
        const res = await fetch(`${API_BASE_URL}/admin/overview`, {
          headers: adminHeaders(s),
        });
        const data = await res.json();
        if (!res.ok) throw new Error(data.error || "Failed to load admin overview.");
        setOverview(data);
      } catch (err: any) {
        setError(err.message);
      }
    },
    [adminHeaders]
  );

  const fetchLive = useCallback(
    async (s: AdminSession) => {
      try {
        const res = await fetch(`${API_BASE_URL}/admin/live`, {
          headers: adminHeaders(s),
        });
        const data: LiveData = await res.json();
        if (!res.ok) throw new Error((data as any).error || "Failed to load live telemetry.");
        setLive(data);
        const label = new Date(data.timestamp || Date.now()).toLocaleTimeString([], {
          hour: "2-digit",
          minute: "2-digit",
          second: "2-digit",
        });
        setHistory((prev) => [
          ...prev.slice(-29),
          {
            time: label,
            online: data.onlineForeground,
            bg: data.onlineBackground,
            temp: data.tempMessagesCount,
          },
        ]);
      } catch (err: any) {
        setError(err.message);
      }
    },
    [adminHeaders]
  );

  const fetchUsers = useCallback(
    async (s: AdminSession, q = "") => {
      try {
        const qs = q.trim() ? `?q=${encodeURIComponent(q.trim())}` : "";
        const res = await fetch(`${API_BASE_URL}/admin/users${qs}`, {
          headers: adminHeaders(s),
        });
        const data = await res.json();
        if (!res.ok) throw new Error(data.error || "Failed to load users.");
        setUsers(data.users || []);
      } catch (err: any) {
        setError(err.message);
      }
    },
    [adminHeaders]
  );

  const fetchReports = useCallback(
    async (s: AdminSession) => {
      try {
        const res = await fetch(`${API_BASE_URL}/admin/reports`, {
          headers: adminHeaders(s),
        });
        const data = await res.json();
        if (!res.ok) throw new Error(data.error || "Failed to load reports.");
        setReports(data.reports || []);
      } catch (err: any) {
        setError(err.message);
      }
    },
    [adminHeaders]
  );

  useEffect(() => {
    if (!session || !autoRefresh || tab !== "live") return;
    pollRef.current = setInterval(() => {
      fetchLive(session);
    }, 3000);
    return () => {
      if (pollRef.current) clearInterval(pollRef.current);
    };
  }, [session, autoRefresh, tab, fetchLive]);

  async function unlockAdminDashboard(e: React.FormEvent) {
    e.preventDefault();
    if (!gUser) return;
    setLoading(true);
    setError(null);
    setNotice(null);
    try {
      const res = await fetch(`${API_BASE_URL}/admin/verify`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          googleCredential: gUser.credential,
          secretPassword: secretPassword.trim(),
        }),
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
      setSecretPassword("");
      setSession(s);
      await Promise.all([fetchOverview(s), fetchLive(s), fetchReports(s), fetchUsers(s)]);
    } catch (err: any) {
      setError(err.message);
    } finally {
      setLoading(false);
    }
  }

  async function updateUserStatus(userId: number, status: "ACTIVE" | "PENDING" | "BANNED") {
    if (!session) return;
    setError(null);
    setNotice(null);
    try {
      const res = await fetch(`${API_BASE_URL}/admin/users/status`, {
        method: "POST",
        headers: adminHeaders(session),
        body: JSON.stringify({ userId, status }),
      });
      const data = await res.json();
      if (!res.ok) throw new Error(data.error || "Could not update user status.");
      setNotice(`User #${userId} status updated to ${status}.`);
      await Promise.all([fetchUsers(session, userSearch), fetchLive(session), fetchReports(session)]);
    } catch (err: any) {
      setError(err.message);
    }
  }

  async function actOnReport(
    reportId: number,
    action: "BAN" | "SET_PENDING" | "ACTIVATE" | "DISMISS"
  ) {
    if (!session) return;
    setError(null);
    setNotice(null);
    try {
      const res = await fetch(`${API_BASE_URL}/admin/reports/action`, {
        method: "POST",
        headers: adminHeaders(session),
        body: JSON.stringify({
          reportId,
          action,
          adminNote: reportNotes[reportId] || "",
        }),
      });
      const data = await res.json();
      if (!res.ok) throw new Error(data.error || "Could not apply report action.");
      setNotice(`Report #${reportId} updated with action: ${action}.`);
      await Promise.all([fetchReports(session), fetchUsers(session, userSearch), fetchLive(session)]);
    } catch (err: any) {
      setError(err.message);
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

          {!gUser ? (
            <div className="mt-4 space-y-5">
              <p className="text-xs text-zinc-400 leading-relaxed">
                Sign in with your authorized Google account (or use Google One-Tap).
                Only accounts listed in <span className="font-mono text-zinc-200">convo_admins</span> can proceed.
              </p>
              <div className="flex justify-center pt-1">
                <GoogleSignInButton />
              </div>
            </div>
          ) : checkingAdmin ? (
            <p className="mt-5 text-xs font-bold text-zinc-300">
              Verifying admin permissions for {gUser.email}...
            </p>
          ) : !isAdmin ? (
            <div className="mt-5 space-y-4">
              <p className="rounded-xl bg-rose-500/15 px-3.5 py-3 text-xs font-bold text-rose-300">
                Access denied. {gUser.email} is not listed as a Convo Admin.
              </p>
              <button
                onClick={signOut}
                className="w-full rounded-xl bg-white/10 py-2.5 text-xs font-bold text-white hover:bg-white/20 transition"
              >
                Sign out &amp; try another account
              </button>
            </div>
          ) : (
            <form onSubmit={unlockAdminDashboard} className="mt-5 space-y-4">
              <p className="text-xs text-zinc-300">
                Signed in as <span className="font-bold text-white">{gUser.email}</span>.
                Enter your <span className="font-bold text-rose-300">secret chat-lock password</span> (from Convo Hide Chat) to unlock the Admin Dashboard.
              </p>
              {!hasHiddenPassword && (
                <p className="rounded-xl bg-amber-500/15 px-3 py-2 text-xs font-semibold text-amber-200">
                  Tip: No chat-lock password is set for this account yet. Set it inside the Convo mobile app (Hide Chat) first.
                </p>
              )}
              <div>
                <label className="text-xs font-bold text-zinc-300">
                  Secret Chat-Lock Password
                </label>
                <input
                  required
                  type="password"
                  autoFocus
                  value={secretPassword}
                  onChange={(e) => setSecretPassword(e.target.value)}
                  placeholder="Enter your hidden chat password"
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
                {loading ? "Verifying..." : "Unlock Admin Dashboard"}
              </button>
            </form>
          )}
        </div>
      </div>
    );
  }

  return (
    <div className="mx-auto max-w-7xl px-5 py-8 space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div>
          <span className="inline-flex items-center gap-1.5 text-xs font-extrabold uppercase tracking-wider text-emerald-400">
            <span className="h-2 w-2 rounded-full bg-emerald-400 animate-pulse" />
            Live Command Center • {session.role}
          </span>
          <h1 className="mt-1 text-2xl sm:text-3xl font-black text-white">
            {session.fullName} (@{session.convoId})
          </h1>
        </div>
        <div className="flex flex-wrap gap-2">
          <button
            onClick={() => setAutoRefresh((v) => !v)}
            className={`inline-flex items-center gap-1.5 rounded-xl border px-3.5 py-2 text-xs font-bold transition ${
              autoRefresh
                ? "border-emerald-500/40 bg-emerald-500/15 text-emerald-300"
                : "border-white/15 bg-white/5 text-zinc-300"
            }`}
          >
            {autoRefresh ? <Pause className="h-3.5 w-3.5" /> : <Play className="h-3.5 w-3.5" />}
            {autoRefresh ? "Live 3s ON" : "Paused"}
          </button>
          <button
            onClick={() =>
              Promise.all([
                fetchOverview(session),
                fetchLive(session),
                fetchReports(session),
                fetchUsers(session, userSearch),
              ])
            }
            className="inline-flex items-center gap-1.5 rounded-xl border border-white/15 bg-white/5 px-3.5 py-2 text-xs font-bold text-white hover:bg-white/10"
          >
            <RefreshCw className="h-3.5 w-3.5" /> Refresh
          </button>
          <button
            onClick={() => {
              setSession(null);
              setOverview(null);
              setLive(null);
            }}
            className="inline-flex items-center gap-1.5 rounded-xl bg-rose-500/15 px-3.5 py-2 text-xs font-bold text-rose-300 hover:bg-rose-500/25"
          >
            <LogOut className="h-3.5 w-3.5" /> Logout
          </button>
        </div>
      </div>

      {/* Navigation Tabs */}
      <div className="flex flex-wrap gap-2 border-b border-white/10 pb-3">
        {[
          { id: "live", label: "Live Telemetry", icon: <Activity className="h-3.5 w-3.5" /> },
          {
            id: "reports",
            label: `Reports (${live?.openReports ?? overview?.stats.openReports ?? 0})`,
            icon: <Flag className="h-3.5 w-3.5" />,
          },
          { id: "users", label: "Users & Status", icon: <Users className="h-3.5 w-3.5" /> },
          { id: "admins", label: "Admins & API Keys", icon: <KeyRound className="h-3.5 w-3.5" /> },
        ].map((t) => (
          <button
            key={t.id}
            onClick={() => {
              setTab(t.id as AdminTab);
              if (t.id === "reports") fetchReports(session);
              if (t.id === "users") fetchUsers(session, userSearch);
              if (t.id === "live") fetchLive(session);
              if (t.id === "admins") fetchOverview(session);
            }}
            className={`inline-flex items-center gap-1.5 rounded-xl px-4 py-2 text-xs font-extrabold transition ${
              tab === t.id
                ? "bg-crimson-600 text-white"
                : "bg-white/5 text-zinc-300 hover:bg-white/10"
            }`}
          >
            {t.icon} {t.label}
          </button>
        ))}
      </div>

      {error && (
        <p className="rounded-xl bg-rose-500/15 px-4 py-2.5 text-xs font-bold text-rose-300">
          {error}
        </p>
      )}
      {notice && (
        <p className="rounded-xl bg-emerald-500/15 px-4 py-2.5 text-xs font-bold text-emerald-300">
          {notice}
        </p>
      )}

      {/* ================= TAB 1: LIVE TELEMETRY ================= */}
      {tab === "live" && live && (
        <div className="space-y-6">
          <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
            <KpiCard
              label="Online WS (FG / BG)"
              value={`${live.onlineForeground} / ${live.onlineBackground}`}
              sub={`${live.totalSessions} total live sockets`}
              icon={<Wifi className="h-4 w-4 text-emerald-400" />}
            />
            <KpiCard
              label="temp_messages Queue"
              value={`${live.tempMessagesCount}`}
              sub={`${live.groupTempDeliveriesCount} group deliveries pending`}
              icon={<Database className="h-4 w-4 text-amber-400" />}
            />
            <KpiCard
              label="Users (Act / Pend / Ban)"
              value={`${live.usersActive} / ${live.usersPending} / ${live.usersBanned}`}
              sub={`${live.totalUsers} total accounts`}
              icon={<Users className="h-4 w-4 text-rose-400" />}
            />
            <KpiCard
              label="JVM Memory / Uptime"
              value={`${live.memoryUsedMb}/${live.memoryMaxMb} MB`}
              sub={`Up ${Math.floor(live.uptimeSeconds / 60)}m • ${live.openReports} open reports`}
              icon={<Activity className="h-4 w-4 text-sky-400" />}
            />
          </div>

          {/* Live SVG Graph */}
          <section className="rounded-3xl border border-white/10 bg-obsidian-800/80 p-6 space-y-4">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <h2 className="text-lg font-black text-white">
                Real-Time WebSocket &amp; Temp Chat Graph
              </h2>
              <div className="flex items-center gap-4 text-[11px] font-bold">
                <span className="inline-flex items-center gap-1.5 text-emerald-300">
                  <span className="h-2.5 w-2.5 rounded-full bg-emerald-400" /> Online WS (FG)
                </span>
                <span className="inline-flex items-center gap-1.5 text-amber-300">
                  <span className="h-2.5 w-2.5 rounded-full bg-amber-400" /> Temp Messages
                </span>
                <span className="inline-flex items-center gap-1.5 text-sky-300">
                  <span className="h-2.5 w-2.5 rounded-full bg-sky-400" /> BG Sync WS
                </span>
              </div>
            </div>
            <LiveSvgChart points={history} />
          </section>

          {/* Active WS Sessions */}
          <section className="rounded-3xl border border-white/10 bg-obsidian-800/80 p-6 space-y-3">
            <h2 className="text-lg font-black text-white">
              Connected WebSockets ({live.sessions.length})
            </h2>
            {live.sessions.length === 0 ? (
              <p className="text-xs text-zinc-400">No active WebSocket connections right now.</p>
            ) : (
              <div className="overflow-x-auto">
                <table className="w-full text-left text-xs">
                  <thead className="border-b border-white/10 text-zinc-400 uppercase">
                    <tr>
                      <th className="py-2 pr-3">User</th>
                      <th className="py-2 pr-3">Convo ID</th>
                      <th className="py-2 pr-3">Mode</th>
                      <th className="py-2 pr-3">Status</th>
                      <th className="py-2 pr-3">Session ID</th>
                      <th className="py-2 text-right">Action</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-white/5 text-zinc-200">
                    {live.sessions.map((s) => (
                      <tr key={s.sessionId}>
                        <td className="py-2.5 pr-3 font-bold text-white">
                          {s.fullName} <span className="text-zinc-500">#{s.userId}</span>
                        </td>
                        <td className="py-2.5 pr-3 text-zinc-300">@{s.convoId}</td>
                        <td className="py-2.5 pr-3">
                          <span
                            className={`rounded-full px-2 py-0.5 text-[10px] font-bold ${
                              s.mode === "foreground"
                                ? "bg-emerald-500/20 text-emerald-300"
                                : "bg-sky-500/20 text-sky-300"
                            }`}
                          >
                            {s.mode}
                          </span>
                        </td>
                        <td className="py-2.5 pr-3">
                          <StatusBadge status={s.status} />
                        </td>
                        <td className="py-2.5 pr-3 font-mono text-[10.5px] text-zinc-400">
                          {s.sessionId}
                        </td>
                        <td className="py-2.5 text-right">
                          {s.userId > 0 && (
                            <button
                              onClick={() => updateUserStatus(s.userId, "BANNED")}
                              className="rounded-lg bg-rose-500/15 px-2.5 py-1 text-[10.5px] font-bold text-rose-300 hover:bg-rose-500/30"
                            >
                              Ban &amp; Kick
                            </button>
                          )}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </section>

          {/* Temp Messages Status */}
          <section className="rounded-3xl border border-white/10 bg-obsidian-800/80 p-6 space-y-4">
            <h2 className="text-lg font-black text-white">
              temp_messages Table Status ({live.tempMessagesCount})
            </h2>
            {Object.keys(live.tempByAction).length > 0 && (
              <div className="flex flex-wrap gap-2">
                {Object.entries(live.tempByAction).map(([act, count]) => (
                  <span
                    key={act}
                    className="rounded-full border border-amber-500/30 bg-amber-500/10 px-3 py-1 text-[11px] font-bold text-amber-200"
                  >
                    {act}: {count}
                  </span>
                ))}
              </div>
            )}
            {live.tempSample.length === 0 ? (
              <p className="text-xs text-emerald-300">
                All caught up — temp_messages table is empty!
              </p>
            ) : (
              <div className="overflow-x-auto">
                <table className="w-full text-left text-xs">
                  <thead className="border-b border-white/10 text-zinc-400 uppercase">
                    <tr>
                      <th className="py-2 pr-3">ID</th>
                      <th className="py-2 pr-3">Action</th>
                      <th className="py-2 pr-3">Sender → Receiver</th>
                      <th className="py-2 pr-3">Group</th>
                      <th className="py-2 pr-3">Retries</th>
                      <th className="py-2">Created</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-white/5 text-zinc-200">
                    {live.tempSample.map((t) => (
                      <tr key={t.id}>
                        <td className="py-2 pr-3 font-mono text-zinc-400">#{t.id}</td>
                        <td className="py-2 pr-3 font-bold text-amber-200">{t.action}</td>
                        <td className="py-2 pr-3">
                          {t.senderId} → {t.receiverId}
                        </td>
                        <td className="py-2 pr-3 text-zinc-400">{t.groupId ?? "-"}</td>
                        <td className="py-2 pr-3">{t.retryCount}</td>
                        <td className="py-2 text-zinc-400">{t.createdAt?.slice(0, 19) ?? "-"}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </section>
        </div>
      )}

      {/* ================= TAB 2: REPORTS ================= */}
      {tab === "reports" && (
        <section className="space-y-4">
          {reports.length === 0 ? (
            <div className="rounded-3xl border border-white/10 bg-obsidian-800/80 p-8 text-center text-sm text-zinc-400">
              No user reports submitted yet.
            </div>
          ) : (
            reports.map((r) => (
              <div
                key={r.id}
                className="rounded-3xl border border-white/10 bg-obsidian-800/80 p-6 space-y-4"
              >
                <div className="flex flex-wrap items-start justify-between gap-3">
                  <div>
                    <div className="flex flex-wrap items-center gap-2">
                      <span className="text-sm font-black text-white">Report #{r.id}</span>
                      <span className="rounded-full bg-rose-500/20 px-2.5 py-0.5 text-[10.5px] font-bold text-rose-300">
                        {r.reason}
                      </span>
                      <span
                        className={`rounded-full px-2.5 py-0.5 text-[10.5px] font-bold ${
                          r.status === "OPEN"
                            ? "bg-amber-500/20 text-amber-300"
                            : r.status === "DISMISSED"
                            ? "bg-zinc-700 text-zinc-300"
                            : "bg-emerald-500/20 text-emerald-300"
                        }`}
                      >
                        {r.status} {r.adminAction !== "NONE" ? `• ${r.adminAction}` : ""}
                      </span>
                    </div>
                    <p className="mt-1.5 text-xs text-zinc-300">
                      <span className="font-bold text-white">{r.reporterName}</span> (#{r.reporterId})
                      {" reported "}
                      <span className="font-bold text-rose-300">{r.reportedUserName}</span> (#
                      {r.reportedUserId}) • Current user status:{" "}
                      <StatusBadge status={r.reportedUserStatus} />
                    </p>
                  </div>
                  <span className="text-[11px] text-zinc-500">
                    {r.createdAt?.slice(0, 19).replace("T", " ")}
                  </span>
                </div>

                {r.note && (
                  <p className="rounded-xl bg-obsidian-900/80 p-3 text-xs text-zinc-200">
                    <span className="font-bold text-zinc-400">Reporter Note:</span> {r.note}
                  </p>
                )}

                {r.recentMessages && r.recentMessages.length > 0 && (
                  <div className="space-y-2 rounded-2xl bg-obsidian-900/80 p-4">
                    <p className="text-[11px] font-extrabold uppercase tracking-wider text-zinc-400">
                      Forwarded Evidence Messages ({r.recentMessages.length})
                    </p>
                    {r.recentMessages.map((m, idx) => (
                      <div
                        key={idx}
                        className="rounded-xl border border-white/5 bg-obsidian-800/80 px-3 py-2 text-xs"
                      >
                        <div className="flex items-center justify-between text-[10.5px]">
                          <span className="font-bold text-rose-300">
                            {m.senderName || `User #${m.senderId}`}
                          </span>
                          <span className="text-zinc-500">
                            {m.timestamp?.slice(0, 16).replace("T", " ")}
                          </span>
                        </div>
                        <p className="mt-1 text-zinc-100">{m.text}</p>
                      </div>
                    ))}
                  </div>
                )}

                <div className="flex flex-wrap items-center gap-2 pt-1">
                  <input
                    value={reportNotes[r.id] || ""}
                    onChange={(e) =>
                      setReportNotes((prev) => ({ ...prev, [r.id]: e.target.value }))
                    }
                    placeholder="Admin action note (optional)..."
                    className="min-w-[200px] flex-1 rounded-xl border border-white/15 bg-obsidian-900 px-3 py-2 text-xs text-white outline-none focus:border-crimson-500"
                  />
                  <button
                    onClick={() => actOnReport(r.id, "BAN")}
                    className="inline-flex items-center gap-1 rounded-xl bg-rose-600 px-3.5 py-2 text-xs font-extrabold text-white hover:bg-rose-500"
                  >
                    <Ban className="h-3.5 w-3.5" /> Ban User
                  </button>
                  <button
                    onClick={() => actOnReport(r.id, "SET_PENDING")}
                    className="inline-flex items-center gap-1 rounded-xl bg-amber-500/20 px-3.5 py-2 text-xs font-extrabold text-amber-300 hover:bg-amber-500/30"
                  >
                    <Clock className="h-3.5 w-3.5" /> Pending
                  </button>
                  <button
                    onClick={() => actOnReport(r.id, "ACTIVATE")}
                    className="inline-flex items-center gap-1 rounded-xl bg-emerald-500/20 px-3.5 py-2 text-xs font-extrabold text-emerald-300 hover:bg-emerald-500/30"
                  >
                    <CheckCircle2 className="h-3.5 w-3.5" /> Activate
                  </button>
                  <button
                    onClick={() => actOnReport(r.id, "DISMISS")}
                    className="rounded-xl bg-white/10 px-3.5 py-2 text-xs font-bold text-zinc-300 hover:bg-white/20"
                  >
                    Dismiss
                  </button>
                </div>
              </div>
            ))
          )}
        </section>
      )}

      {/* ================= TAB 3: USERS & STATUS ================= */}
      {tab === "users" && (
        <section className="rounded-3xl border border-white/10 bg-obsidian-800/80 p-6 space-y-4">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <h2 className="text-xl font-black text-white">Users ({users.length})</h2>
            <div className="flex gap-2">
              <div className="relative">
                <Search className="absolute left-3 top-2.5 h-3.5 w-3.5 text-zinc-400" />
                <input
                  value={userSearch}
                  onChange={(e) => setUserSearch(e.target.value)}
                  onKeyDown={(e) => e.key === "Enter" && fetchUsers(session, userSearch)}
                  placeholder="Search name, @id, email..."
                  className="rounded-xl border border-white/15 bg-obsidian-900 pl-8 pr-3 py-2 text-xs text-white outline-none focus:border-crimson-500"
                />
              </div>
              <button
                onClick={() => fetchUsers(session, userSearch)}
                className="rounded-xl bg-crimson-600 px-3.5 py-2 text-xs font-bold text-white hover:bg-crimson-500"
              >
                Search
              </button>
            </div>
          </div>

          <div className="overflow-x-auto">
            <table className="w-full text-left text-xs">
              <thead className="border-b border-white/10 text-zinc-400 uppercase">
                <tr>
                  <th className="py-2 pr-3">User</th>
                  <th className="py-2 pr-3">Email</th>
                  <th className="py-2 pr-3">WS</th>
                  <th className="py-2 pr-3">Status</th>
                  <th className="py-2 text-right">Moderation</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-white/5 text-zinc-200">
                {users.map((u) => (
                  <tr key={u.id}>
                    <td className="py-2.5 pr-3">
                      <span className="font-bold text-white">{u.fullName}</span>
                      <span className="ml-1.5 text-zinc-400">@{u.convoId} #{u.id}</span>
                    </td>
                    <td className="py-2.5 pr-3 text-zinc-400">{u.email}</td>
                    <td className="py-2.5 pr-3">
                      <span
                        className={`inline-flex items-center gap-1 text-[10.5px] font-bold ${
                          u.online ? "text-emerald-300" : "text-zinc-500"
                        }`}
                      >
                        <span
                          className={`h-2 w-2 rounded-full ${
                            u.online ? "bg-emerald-400" : "bg-zinc-600"
                          }`}
                        />
                        {u.online ? "Online" : "Offline"}
                      </span>
                    </td>
                    <td className="py-2.5 pr-3">
                      <StatusBadge status={u.status} />
                    </td>
                    <td className="py-2.5 text-right space-x-1.5 whitespace-nowrap">
                      <button
                        onClick={() => updateUserStatus(u.id, "ACTIVE")}
                        className="rounded-lg bg-emerald-500/15 px-2.5 py-1 text-[10.5px] font-bold text-emerald-300 hover:bg-emerald-500/30"
                      >
                        Active
                      </button>
                      <button
                        onClick={() => updateUserStatus(u.id, "PENDING")}
                        className="rounded-lg bg-amber-500/15 px-2.5 py-1 text-[10.5px] font-bold text-amber-300 hover:bg-amber-500/30"
                      >
                        Pending
                      </button>
                      <button
                        onClick={() => updateUserStatus(u.id, "BANNED")}
                        className="rounded-lg bg-rose-500/15 px-2.5 py-1 text-[10.5px] font-bold text-rose-300 hover:bg-rose-500/30"
                      >
                        Ban
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </section>
      )}

      {/* ================= TAB 4: ADMINS & API KEYS ================= */}
      {tab === "admins" && overview && (
        <div className="space-y-6">
          <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
            <KpiCard label="Users" value={`${overview.stats.users}`} icon={<Users className="h-4 w-4 text-rose-400" />} />
            <KpiCard label="Workspaces" value={`${overview.stats.workspaces}`} icon={<Shield className="h-4 w-4 text-teal-400" />} />
            <KpiCard label="Active API Keys" value={`${overview.stats.activeApiKeys}`} icon={<KeyRound className="h-4 w-4 text-indigo-400" />} />
            <KpiCard
              label="Tokens Remaining"
              value={overview.stats.totalTokensRemaining.toLocaleString("en-IN")}
              icon={<Coins className="h-4 w-4 text-amber-400" />}
            />
          </div>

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
                <div
                  key={a.adminId}
                  className="flex items-center justify-between rounded-xl border border-white/10 bg-obsidian-900/70 px-4 py-3 text-sm"
                >
                  <div>
                    <span className="font-bold text-white">{a.fullName || a.convoId}</span>
                    <span className="ml-2 text-xs text-zinc-400">
                      @{a.convoId} (userId #{a.userId})
                    </span>
                    <span className="ml-2 rounded-full bg-crimson-500/20 px-2 py-0.5 text-[10px] font-bold text-rose-300">
                      {a.role}
                    </span>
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
                  <div
                    key={k.id}
                    className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-white/10 bg-obsidian-900/70 px-4 py-3"
                  >
                    <div>
                      <span className="font-bold text-white">{k.label}</span>
                      <span className="ml-2 font-mono text-xs text-zinc-400">{k.keyPrefix}</span>
                      <span
                        className={`ml-2 rounded-full px-2 py-0.5 text-[10px] font-bold ${
                          k.active
                            ? "bg-emerald-500/20 text-emerald-300"
                            : "bg-zinc-700 text-zinc-300"
                        }`}
                      >
                        {k.active ? "Active" : "Revoked"}
                      </span>
                    </div>
                    <div className="flex items-center gap-2 text-xs">
                      <span className="font-extrabold text-amber-300">
                        {k.tokenBalance.toLocaleString("en-IN")} left
                      </span>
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
        </div>
      )}
    </div>
  );
}

function KpiCard({
  label,
  value,
  sub,
  icon,
}: {
  label: string;
  value: string;
  sub?: string;
  icon: React.ReactNode;
}) {
  return (
    <div className="rounded-2xl border border-white/10 bg-obsidian-800/80 p-5">
      <div className="flex items-center gap-2 text-xs font-bold text-zinc-400">
        {icon} {label}
      </div>
      <p className="mt-2 text-2xl font-black text-white">{value}</p>
      {sub && <p className="mt-1 text-[11px] text-zinc-400">{sub}</p>}
    </div>
  );
}

function StatusBadge({ status }: { status: string }) {
  const s = (status || "ACTIVE").toUpperCase();
  const cls =
    s === "BANNED"
      ? "bg-rose-500/20 text-rose-300"
      : s === "PENDING"
      ? "bg-amber-500/20 text-amber-300"
      : "bg-emerald-500/20 text-emerald-300";
  return <span className={`rounded-full px-2 py-0.5 text-[10px] font-bold ${cls}`}>{s}</span>;
}

function LiveSvgChart({ points }: { points: GraphPoint[] }) {
  const w = 720;
  const h = 190;
  const pad = 24;
  const maxVal = Math.max(
    4,
    ...points.flatMap((p) => [p.online, p.bg, p.temp])
  );

  const toXY = (val: number, idx: number) => {
    const x =
      points.length <= 1
        ? pad
        : pad + (idx / (points.length - 1)) * (w - pad * 2);
    const y = h - pad - (val / maxVal) * (h - pad * 2);
    return `${x.toFixed(1)},${y.toFixed(1)}`;
  };

  const line = (key: "online" | "bg" | "temp") =>
    points.map((p, i) => toXY(p[key], i)).join(" ");

  if (points.length === 0) {
    return (
      <div className="flex h-[190px] items-center justify-center text-xs text-zinc-400">
        Collecting live telemetry points...
      </div>
    );
  }

  return (
    <div className="w-full overflow-x-auto">
      <svg viewBox={`0 0 ${w} ${h}`} className="h-[190px] w-full min-w-[420px]">
        {[0, 0.25, 0.5, 0.75, 1].map((f) => {
          const y = h - pad - f * (h - pad * 2);
          return (
            <g key={f}>
              <line
                x1={pad}
                y1={y}
                x2={w - pad}
                y2={y}
                stroke="rgba(255,255,255,0.08)"
                strokeDasharray="4 4"
              />
              <text x={2} y={y + 3} fontSize="10" fill="#71717a">
                {Math.round(f * maxVal)}
              </text>
            </g>
          );
        })}
        <polyline
          fill="none"
          stroke="#38bdf8"
          strokeWidth="2"
          points={line("bg")}
        />
        <polyline
          fill="none"
          stroke="#fbbf24"
          strokeWidth="2.5"
          points={line("temp")}
        />
        <polyline
          fill="none"
          stroke="#34d399"
          strokeWidth="3"
          points={line("online")}
        />
      </svg>
      <div className="mt-1 flex justify-between px-6 text-[10px] text-zinc-500">
        <span>{points[0]?.time}</span>
        <span>{points[points.length - 1]?.time}</span>
      </div>
    </div>
  );
}
