"use client";

import Link from "next/link";
import { MessageSquare, Code2, BookOpen, MapPin, Shield, LogOut } from "lucide-react";
import { GoogleSignInButton, useGoogleAuth } from "@/components/GoogleAuthContext";

export function Navbar() {
  const { user, isAdmin, signOut } = useGoogleAuth();

  return (
    <header className="sticky top-0 z-50 border-b border-white/10 bg-obsidian-900/80 backdrop-blur-xl">
      <div className="mx-auto flex max-w-6xl items-center justify-between px-5 py-4 gap-3">
        <Link href="/" className="flex items-center gap-2.5 shrink-0">
          <span className="flex h-9 w-9 items-center justify-center rounded-xl bg-gradient-to-br from-crimson-500 to-rose-800 shadow-lg shadow-crimson-600/30">
            <MessageSquare className="h-5 w-5 text-white" />
          </span>
          <span className="text-xl font-black tracking-tight text-white">
            Convo
          </span>
        </Link>

        <nav className="flex items-center gap-2 sm:gap-5 text-sm font-semibold text-zinc-300">
          <Link href="/workspaces" className="flex items-center gap-1.5 hover:text-white transition">
            <MapPin className="h-4 w-4 text-teal-400" />
            <span className="hidden md:inline">Workspaces</span>
          </Link>
          <Link href="/docs" className="flex items-center gap-1.5 hover:text-white transition">
            <BookOpen className="h-4 w-4 text-rose-400" />
            <span className="hidden md:inline">Docs</span>
          </Link>
          {/* ONLY shown after signing in with Google/One-Tap if account is in convo_admins! */}
          {user && isAdmin && (
            <Link
              href="/admin"
              className="inline-flex items-center gap-1.5 rounded-xl border border-rose-500/40 bg-rose-500/15 px-3 py-1.5 text-xs font-extrabold text-rose-300 hover:bg-rose-500/25 transition"
            >
              <Shield className="h-3.5 w-3.5" />
              <span>Admin</span>
            </Link>
          )}
          <Link
            href="/developers"
            className="hidden sm:flex items-center gap-1.5 rounded-xl bg-crimson-600 px-3.5 py-2 text-xs font-bold text-white shadow-lg shadow-crimson-600/25 hover:bg-crimson-500 transition"
          >
            <Code2 className="h-4 w-4" />
            <span>Business API</span>
          </Link>
          {user ? (
            <div className="flex items-center gap-2 rounded-full border border-white/10 bg-white/5 pl-1 pr-2.5 py-1">
              {user.picture ? (
                // eslint-disable-next-line @next/next/no-img-element
                <img
                  src={user.picture}
                  alt={user.name}
                  className="h-7 w-7 rounded-full object-cover"
                />
              ) : (
                <span className="flex h-7 w-7 items-center justify-center rounded-full bg-crimson-600 text-xs font-bold text-white">
                  {user.name.slice(0, 1).toUpperCase()}
                </span>
              )}
              <span className="hidden lg:inline max-w-[110px] truncate text-xs text-white">
                {user.name.split(" ")[0]}
              </span>
              <button
                onClick={signOut}
                title="Sign out"
                className="text-zinc-400 hover:text-rose-300 transition"
              >
                <LogOut className="h-3.5 w-3.5" />
              </button>
            </div>
          ) : (
            <GoogleSignInButton />
          )}
        </nav>
      </div>
    </header>
  );
}
