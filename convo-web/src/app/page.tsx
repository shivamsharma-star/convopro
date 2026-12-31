import Link from "next/link";
import {
  ArrowRight,
  MapPin,
  PhoneCall,
  ShieldCheck,
  Store,
  MessageCircleHeart,
  Users,
  Sparkles,
  Check,
  Globe,
} from "lucide-react";

export default function HomePage() {
  return (
    <div className="mx-auto max-w-6xl px-5">
      {/* HERO — Pure Brand Promotion (zero technical jargon) */}
      <section className="pt-16 pb-16 sm:pt-24 sm:pb-22 text-center">
        <div className="inline-flex items-center gap-2 rounded-full border border-crimson-500/30 bg-crimson-500/10 px-4 py-1.5 text-xs font-bold uppercase tracking-wider text-rose-300">
          <Sparkles className="h-3.5 w-3.5" /> Private • Instant • Made for Everyone
        </div>
        <h1 className="mx-auto mt-6 max-w-4xl text-4xl font-black tracking-tight text-white sm:text-6xl leading-[1.08]">
          Conversations that feel{" "}
          <span className="bg-gradient-to-r from-rose-400 via-crimson-500 to-amber-300 bg-clip-text text-transparent">
            closer, faster, and truly yours
          </span>
        </h1>
        <p className="mx-auto mt-6 max-w-2xl text-base text-zinc-300 sm:text-lg leading-relaxed">
          Message friends, make crystal-clear voice and video calls, discover
          trusted local businesses right on the map, and stay connected with your
          customers—all in one effortless app.
        </p>

        <div className="mt-9 flex flex-wrap items-center justify-center gap-4">
          <Link
            href="/workspaces"
            className="inline-flex items-center gap-2 rounded-2xl bg-crimson-600 px-8 py-4 text-sm font-extrabold text-white shadow-xl shadow-crimson-600/30 hover:bg-crimson-500 transition"
          >
            Find Businesses Nearby <ArrowRight className="h-4 w-4" />
          </Link>
          <Link
            href="/developers"
            className="inline-flex items-center gap-2 rounded-2xl border border-white/15 bg-white/5 px-8 py-4 text-sm font-bold text-zinc-100 hover:bg-white/10 transition"
          >
            For Businesses &amp; Brands
          </Link>
        </div>
      </section>

      {/* SIMPLE HUMAN BENEFITS */}
      <section className="grid gap-5 sm:grid-cols-2 lg:grid-cols-3 py-8">
        {[
          {
            icon: <MessageCircleHeart className="h-6 w-6 text-rose-400" />,
            title: "Effortless Everyday Chat",
            desc: "Send messages, photos, and voice notes with instant delivery confirmation and smooth, expressive animations.",
          },
          {
            icon: <PhoneCall className="h-6 w-6 text-emerald-400" />,
            title: "Crystal-Clear Calling",
            desc: "Enjoy reliable voice and video calls that ring loud and clear, show real caller photos, and let you choose your favorite tone.",
          },
          {
            icon: <ShieldCheck className="h-6 w-6 text-amber-400" />,
            title: "Built Around Privacy",
            desc: "You stay in full control of who finds you, who sees you, and how long your conversations stay around.",
          },
          {
            icon: <Store className="h-6 w-6 text-teal-400" />,
            title: "Business Workspaces",
            desc: "Give your shop, clinic, office, or team a dedicated home where your whole staff can reply to customers together.",
          },
          {
            icon: <MapPin className="h-6 w-6 text-pink-400" />,
            title: "Discover on the Map",
            desc: "Pin your business location so nearby people can find you in seconds and tap once to message or call.",
          },
          {
            icon: <Globe className="h-6 w-6 text-indigo-400" />,
            title: "One Tap from Your Website",
            desc: "Let visitors on your own website talk or call your team right away—even if they don’t have an account yet.",
          },
        ].map((f) => (
          <div
            key={f.title}
            className="rounded-3xl border border-white/10 bg-obsidian-800/75 p-7 backdrop-blur"
          >
            <div className="mb-4 inline-flex h-12 w-12 items-center justify-center rounded-2xl bg-white/5 border border-white/10">
              {f.icon}
            </div>
            <h3 className="text-lg font-extrabold text-white">{f.title}</h3>
            <p className="mt-2 text-sm text-zinc-400 leading-relaxed">{f.desc}</p>
          </div>
        ))}
      </section>

      {/* FOR BUSINESSES SHOWCASE */}
      <section className="mt-14 rounded-3xl border border-white/10 bg-gradient-to-br from-obsidian-800 via-crimson-900/25 to-obsidian-850 p-8 sm:p-12">
        <div className="grid gap-10 lg:grid-cols-2 items-center">
          <div>
            <span className="text-xs font-extrabold uppercase tracking-wider text-rose-300">
              Grow With Convo
            </span>
            <h2 className="mt-2 text-3xl sm:text-4xl font-black text-white leading-tight">
              Be reachable wherever your customers are
            </h2>
            <p className="mt-4 text-sm sm:text-base text-zinc-300 leading-relaxed">
              Whether you run a local store, a fast-growing startup, or a global
              community, Convo keeps every customer conversation, order update,
              and support call simple, personal, and fast.
            </p>
            <div className="mt-7 flex flex-wrap gap-3">
              <Link
                href="/workspaces"
                className="inline-flex items-center gap-2 rounded-xl bg-white px-6 py-3 text-sm font-extrabold text-obsidian-900 hover:bg-zinc-200 transition"
              >
                <MapPin className="h-4 w-4 text-teal-600" /> Explore Directory
              </Link>
              <Link
                href="/developers"
                className="inline-flex items-center gap-2 rounded-xl border border-white/20 px-6 py-3 text-sm font-bold text-white hover:bg-white/10 transition"
              >
                Business Plans
              </Link>
            </div>
          </div>

          <div className="grid gap-4 sm:grid-cols-2">
            {[
              { title: "Personal & Private", note: "Your chats stay between you and the people you trust." },
              { title: "Real Team Inboxes", note: "Multiple teammates reply under one verified business name." },
              { title: "No Account Needed", note: "Website visitors can reach your team as friendly guests." },
              { title: "Always Crisp Audio", note: "Fast, natural voice & video calls anytime you need." },
            ].map((item) => (
              <div
                key={item.title}
                className="rounded-2xl border border-white/10 bg-black/30 p-5"
              >
                <div className="flex items-center gap-2 text-sm font-extrabold text-white">
                  <Check className="h-4 w-4 text-emerald-400 shrink-0" />
                  {item.title}
                </div>
                <p className="mt-2 text-xs text-zinc-400 leading-relaxed">{item.note}</p>
              </div>
            ))}
          </div>
        </div>
      </section>

      {/* COMMUNITY STRIP */}
      <section className="mt-20 mb-8 text-center">
        <Users className="mx-auto h-10 w-10 text-rose-400" />
        <h2 className="mt-4 text-3xl font-black text-white sm:text-4xl">
          Simple enough for family. Ready for your business.
        </h2>
        <p className="mx-auto mt-3 max-w-xl text-sm text-zinc-400">
          Start chatting in seconds, discover businesses around you, and turn every
          message into a real connection.
        </p>
        <div className="mt-7 flex justify-center gap-4">
          <Link
            href="/workspaces"
            className="rounded-2xl bg-crimson-600 px-8 py-3.5 text-sm font-extrabold text-white shadow-lg shadow-crimson-600/30 hover:bg-crimson-500 transition"
          >
            Browse Workspaces
          </Link>
        </div>
      </section>
    </div>
  );
}
