import type { Metadata } from "next";
import "./globals.css";
import { Navbar } from "@/components/Navbar";
import { GoogleAuthProvider } from "@/components/GoogleAuthContext";

export const metadata: Metadata = {
  title: "Convo — Real-Time Messaging, Calling, Workspaces & Developer API",
  description:
    "Connect people and businesses with Convo messaging, HD WebRTC calls, map-discoverable Workspaces, and the paid Convo Developer API & Node.js SDK.",
};

export default function RootLayout({
  children,
}: {
  children: React.ReactNode;
}) {
  return (
    <html lang="en">
      <body className="antialiased">
        <GoogleAuthProvider>
          <Navbar />
          <main>{children}</main>
          <footer className="mt-24 border-t border-white/10 py-10 text-center text-sm text-zinc-400">
            <div className="mx-auto max-w-6xl px-5">
              <p className="font-semibold text-zinc-200">
                Convo by Softmax Technologies and IT Services
              </p>
              <p className="mt-1">
                Real-time messaging, calling, map-enabled workspaces &amp; developer API platform.
              </p>
            </div>
          </footer>
        </GoogleAuthProvider>
      </body>
    </html>
  );
}
