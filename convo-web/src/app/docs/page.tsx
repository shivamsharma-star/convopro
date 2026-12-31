export default function DocsPage() {
  return (
    <div className="mx-auto max-w-4xl px-5 py-12 space-y-12">
      <div>
        <span className="text-xs font-extrabold uppercase tracking-wider text-rose-400">
          Documentation • v1
        </span>
        <h1 className="mt-2 text-4xl font-black text-white">
          Convo Developer API &amp; Node.js SDK
        </h1>
        <p className="mt-3 text-zinc-300 leading-relaxed">
          Integrate Convo real-time messaging, voice/video call initiation, org
          Workspace support widgets, and map search into any platform. Authenticate
          requests using{" "}
          <code className="rounded bg-white/10 px-1.5 py-0.5 text-rose-200">
            Authorization: Bearer ck_live_...
          </code>{" "}
          or{" "}
          <code className="rounded bg-white/10 px-1.5 py-0.5 text-rose-200">
            X-API-Key
          </code>
          .
        </p>
        <p className="mt-2 text-xs text-zinc-400">
          Configured via your SDK client or <code className="text-teal-300">CONVO_API_URL</code> environment variable.
        </p>
      </div>

      {/* INSTALL */}
      <section className="space-y-3">
        <h2 className="text-2xl font-black text-white">1. Install the Node.js SDK</h2>
        <pre className="overflow-x-auto rounded-2xl border border-white/10 bg-[#070607] p-4 text-sm text-rose-200">
{`npm install @softmax/convo-sdk`}
        </pre>
        <p className="text-sm text-zinc-400">
          Zero dependencies. Built on native <code>fetch</code> for Node 18+, Next.js, Express, Fastify, Bun &amp; Deno.
        </p>
      </section>

      {/* USE CASE 1 */}
      <section className="space-y-3">
        <h2 className="text-2xl font-black text-white">
          2. Website Guest (No Convo Account) → Workspace Chat &amp; Calls
        </h2>
        <p className="text-sm text-zinc-300">
          Visitors without a Convo account join as <strong>Guest</strong> using the exact same WebSocket protocol — zero bloated user rows stored in the database! Signed-in Convo ID users automatically use their real Convo identity.
        </p>
        <pre className="overflow-x-auto rounded-2xl border border-white/10 bg-[#070607] p-5 text-xs sm:text-sm text-zinc-200">
{`import { ConvoClient } from "@softmax/convo-sdk";

const convo = new ConvoClient({ apiKey: process.env.CONVO_API_KEY });

// Option A: Short-lived WS ticket for live chat + WebRTC audio/video calls in browser
const ticket = await convo.realtime.createWsTicket({
  workspaceCode: "ACME-SUPPORT",
  guestName: "Priya", // or pass customerConvoId: "priya_s"
});
// Connect browser WebSocket directly to: ticket.wsUrl

// Option B: Direct message via same WS pipeline (1 token)
await convo.workspaces.sendMessage({
  workspaceCode: "ACME-SUPPORT",
  guestName: "Priya",
  text: "Hi, I need a quote for 50 licenses!",
});

// Option C: Initiate live audio/video call to Workspace admin (5 tokens)
const wsCall = await convo.calls.initiate({
  workspaceCode: "ACME-SUPPORT",
  guestName: "Priya",
  callType: "video", // "audio" or "video"
});`}
        </pre>
      </section>

      {/* USE CASE 2 */}
      <section className="space-y-3">
        <h2 className="text-2xl font-black text-white">
          3. Workspace → User Convo ID (Transactional Alerts like Email)
        </h2>
        <p className="text-sm text-zinc-300">
          Send order updates, invoices, OTPs, and reminders from your backend directly into a user&apos;s Convo inbox (<strong>1 token</strong>).
        </p>
        <pre className="overflow-x-auto rounded-2xl border border-white/10 bg-[#070607] p-5 text-xs sm:text-sm text-zinc-200">
{`await convo.workspaces.replyAsWorkspace({
  workspaceCode: "ACME-SUPPORT",
  customerConvoId: "rohit_verma",
  text: "Your booking #9081 is confirmed for 5:00 PM today.",
});`}
        </pre>
      </section>

      {/* USE CASE 3 */}
      <section className="space-y-3">
        <h2 className="text-2xl font-black text-white">
          4. Gaming Platforms &amp; WebRTC (User A ↔ User B)
        </h2>
        <p className="text-sm text-zinc-300">
          Power direct messaging and real-time voice/video call rings between players or users inside external apps.
        </p>
        <pre className="overflow-x-auto rounded-2xl border border-white/10 bg-[#070607] p-5 text-xs sm:text-sm text-zinc-200">
{`// Direct message (1 token)
await convo.messages.send({
  fromConvoId: "player_alpha",
  toConvoId: "player_beta",
  text: "GG! Rematch?",
});

// Initiate HD WebRTC voice/video call ring (5 tokens)
const call = await convo.calls.initiate({
  fromConvoId: "player_alpha",
  toConvoId: "player_beta",
  callType: "audio",
});
console.log(call.callId, call.signalingWs);`}
        </pre>
      </section>

      {/* USE CASE 4 */}
      <section className="space-y-3">
        <h2 className="text-2xl font-black text-white">
          5. Free Workspace Map &amp; Proximity Search
        </h2>
        <pre className="overflow-x-auto rounded-2xl border border-white/10 bg-[#070607] p-5 text-xs sm:text-sm text-zinc-200">
{`const nearby = await convo.workspaces.search({
  keyword: "clinic",
  lat: 22.7196,
  lng: 75.8577,
  maxKm: 20,
});`}
        </pre>
      </section>

      {/* CURL */}
      <section className="space-y-3">
        <h2 className="text-2xl font-black text-white">6. Raw REST cURL Example</h2>
        <pre className="overflow-x-auto rounded-2xl border border-white/10 bg-[#070607] p-5 text-xs text-teal-200">
{`curl -X POST "$CONVO_API_URL/api/v1/messages/send" \\
  -H "Authorization: Bearer ck_live_YOUR_KEY" \\
  -H "Content-Type: application/json" \\
  -d '{"fromConvoId":"alice","toConvoId":"bob","text":"Hello via Convo API!"}'`}
        </pre>
      </section>

      {/* PRICING & ERRORS */}
      <section className="space-y-4">
        <h2 className="text-2xl font-black text-white">Token Costs &amp; HTTP Codes</h2>
        <div className="overflow-x-auto rounded-2xl border border-white/10">
          <table className="w-full text-left text-sm">
            <thead className="bg-white/5 text-zinc-200">
              <tr>
                <th className="p-3.5">Endpoint</th>
                <th className="p-3.5">Tokens</th>
                <th className="p-3.5">Notes</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-white/10 text-zinc-300">
              <tr><td className="p-3.5 font-mono text-xs">POST /api/v1/messages/send</td><td className="p-3.5">1</td><td className="p-3.5">User A → User B message</td></tr>
              <tr><td className="p-3.5 font-mono text-xs">POST /api/v1/workspaces/message</td><td className="p-3.5">1</td><td className="p-3.5">Website ↔ Workspace</td></tr>
              <tr><td className="p-3.5 font-mono text-xs">POST /api/v1/calls/initiate</td><td className="p-3.5">5</td><td className="p-3.5">WebRTC ring push</td></tr>
              <tr><td className="p-3.5 font-mono text-xs">GET /api/v1/workspaces/search</td><td className="p-3.5">0</td><td className="p-3.5">Free map discovery</td></tr>
              <tr><td className="p-3.5 font-mono text-xs">GET /api/v1/usage</td><td className="p-3.5">0</td><td className="p-3.5">Live balance &amp; ledger</td></tr>
            </tbody>
          </table>
        </div>
        <p className="text-xs text-zinc-400">
          Error codes: <code>401</code> invalid/missing API key • <code>402</code> insufficient token balance • <code>400</code> invalid payload • <code>404</code> workspace not found.
        </p>
      </section>
    </div>
  );
}
