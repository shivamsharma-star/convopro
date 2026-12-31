"use client";

import { useState, useEffect } from "react";
import { MapPin, Search, ExternalLink, Store } from "lucide-react";
import { API_BASE_URL } from "@/lib/config";

interface WorkspaceItem {
  id: number;
  workspaceCode: string;
  name: string;
  category: string;
  location: string;
  latitude?: number;
  longitude?: number;
  about: string;
}

export default function WorkspacesDirectoryPage() {
  const [query, setQuery] = useState("");
  const [items, setItems] = useState<WorkspaceItem[]>([]);
  const [loading, setLoading] = useState(false);

  async function search(q: string) {
    setLoading(true);
    try {
      const res = await fetch(
        `${API_BASE_URL}/api/v1/workspaces/search?keyword=${encodeURIComponent(q.trim())}`
      );
      if (res.ok) {
        const data = await res.json();
        setItems(Array.isArray(data) ? data : []);
      }
    } catch {
      setItems([]);
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    search("");
  }, []);

  return (
    <div className="mx-auto max-w-6xl px-5 py-12 space-y-8">
      <div>
        <span className="text-xs font-extrabold uppercase tracking-wider text-teal-400">
          Business Directory &amp; Map
        </span>
        <h1 className="mt-2 text-3xl sm:text-4xl font-black text-white">
          Find Convo Workspaces
        </h1>
        <p className="mt-2 text-sm text-zinc-400">
          Search verified businesses by name, @workspaceCode, category, or city.
        </p>
      </div>

      <form
        onSubmit={(e) => {
          e.preventDefault();
          search(query);
        }}
        className="flex gap-3"
      >
        <div className="relative flex-1">
          <Search className="absolute left-4 top-1/2 h-4 w-4 -translate-y-1/2 text-zinc-400" />
          <input
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            placeholder="Search clinic, store, @code, or city..."
            className="w-full rounded-2xl border border-white/15 bg-obsidian-800 py-3 pl-11 pr-4 text-sm text-white outline-none focus:border-teal-500"
          />
        </div>
        <button
          type="submit"
          className="rounded-2xl bg-teal-600 px-6 py-3 text-sm font-extrabold text-white hover:bg-teal-500 transition"
        >
          Search
        </button>
      </form>

      {loading ? (
        <p className="text-sm text-zinc-400">Loading workspaces...</p>
      ) : items.length === 0 ? (
        <div className="rounded-3xl border border-white/10 bg-obsidian-800/60 p-10 text-center">
          <Store className="mx-auto h-10 w-10 text-zinc-500" />
          <p className="mt-3 text-sm text-zinc-300">
            No public workspaces matched your search yet.
          </p>
          <p className="mt-1 text-xs text-zinc-500">
            Businesses can pin their Workspace on the map right inside the Convo mobile app!
          </p>
        </div>
      ) : (
        <div className="grid gap-5 sm:grid-cols-2 lg:grid-cols-3">
          {items.map((w) => (
            <div
              key={w.id}
              className="rounded-3xl border border-white/10 bg-obsidian-800/80 p-6 flex flex-col"
            >
              <div className="flex items-start justify-between gap-3">
                <div>
                  <h3 className="font-extrabold text-white">{w.name}</h3>
                  <p className="text-xs font-bold text-teal-300">@{w.workspaceCode}</p>
                </div>
                {w.category && (
                  <span className="rounded-full bg-white/10 px-2.5 py-0.5 text-[11px] font-semibold text-zinc-200">
                    {w.category}
                  </span>
                )}
              </div>
              {w.about && (
                <p className="mt-3 text-xs text-zinc-400 line-clamp-2 flex-1">{w.about}</p>
              )}
              {w.location && (
                <p className="mt-3 flex items-center gap-1.5 text-xs text-zinc-300">
                  <MapPin className="h-3.5 w-3.5 text-rose-400 shrink-0" />
                  <span className="truncate">{w.location}</span>
                </p>
              )}
              {w.latitude !== undefined && w.longitude !== undefined && (
                <a
                  href={`https://www.openstreetmap.org/?mlat=${w.latitude}&mlon=${w.longitude}#map=15/${w.latitude}/${w.longitude}`}
                  target="_blank"
                  rel="noreferrer"
                  className="mt-4 inline-flex items-center justify-center gap-1.5 rounded-xl bg-teal-600/20 border border-teal-500/30 py-2 text-xs font-bold text-teal-200 hover:bg-teal-600/35 transition"
                >
                  Open on Map <ExternalLink className="h-3.5 w-3.5" />
                </a>
              )}
            </div>
          ))}
        </div>
      )}
    </div>
  );
}
