import Link from "next/link";
import { MessageSquare, Code2, BookOpen, MapPin } from "lucide-react";

export function Navbar() {
  return (
    <header className="sticky top-0 z-50 border-b border-white/10 bg-obsidian-900/80 backdrop-blur-xl">
      <div className="mx-auto flex max-w-6xl items-center justify-between px-5 py-4">
        <Link href="/" className="flex items-center gap-2.5">
          <span className="flex h-9 w-9 items-center justify-center rounded-xl bg-gradient-to-br from-crimson-500 to-rose-800 shadow-lg shadow-crimson-600/30">
            <MessageSquare className="h-5 w-5 text-white" />
          </span>
          <span className="text-xl font-black tracking-tight text-white">
            Convo
          </span>
        </Link>

        <nav className="flex items-center gap-2 sm:gap-6 text-sm font-semibold text-zinc-300">
          <Link href="/workspaces" className="flex items-center gap-1.5 hover:text-white transition">
            <MapPin className="h-4 w-4 text-teal-400" />
            <span className="hidden sm:inline">Workspaces</span>
          </Link>
          <Link href="/docs" className="flex items-center gap-1.5 hover:text-white transition">
            <BookOpen className="h-4 w-4 text-rose-400" />
            <span className="hidden sm:inline">Docs</span>
          </Link>
          <Link href="/admin" className="hidden sm:inline text-zinc-400 hover:text-white transition">
            Admin
          </Link>
          <Link
            href="/developers"
            className="flex items-center gap-1.5 rounded-xl bg-crimson-600 px-4 py-2 text-white shadow-lg shadow-crimson-600/25 hover:bg-crimson-500 transition"
          >
            <Code2 className="h-4 w-4" />
            <span>Business API</span>
          </Link>
        </nav>
      </div>
    </header>
  );
}
