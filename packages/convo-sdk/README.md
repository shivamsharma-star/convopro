# @softmax/convo-sdk

Official **zero-dependency** Node.js SDK for the **Convo Messaging, Calling & Workspace API**.

Works with **Node.js 18+**, Next.js (App Router / Server Actions), Express, Fastify, NestJS, Bun, and Deno.

## Install

```bash
npm install @softmax/convo-sdk
```

*(Local workspace install: `npm install ../packages/convo-sdk`)*

## Quick Start

```js
const { ConvoClient } = require("@softmax/convo-sdk");

const convo = new ConvoClient({
  apiKey: process.env.CONVO_API_KEY, // ck_live_...
});

// 1) User A -> User B chat (gaming platforms, marketplaces, WebRTC apps)
await convo.messages.send({
  fromConvoId: "player_one",
  toConvoId: "player_two",
  text: "Squad up! Match starts in 2 minutes 🎮",
});

// 2) Website visitor -> Your Org Workspace inbox
await convo.workspaces.sendMessage({
  workspaceCode: "ACME-SUPPORT",
  visitorName: "Riya",
  text: "Need help with Order #4821",
});

// 3) Org Workspace -> User Convo ID (server-side email-style transactional alert!)
await convo.workspaces.replyAsWorkspace({
  workspaceCode: "ACME-SUPPORT",
  customerConvoId: "riya_sharma",
  text: "Your order #4821 has shipped! Track live in Convo.",
});

// 4) Trigger a WebRTC Voice / Video Call ring on Convo mobile app
await convo.calls.initiate({
  fromConvoId: "support_bot",
  workspaceId: 12,
  callType: "audio",
});

// 5) Free workspace directory & map proximity search (0 tokens)
const nearby = await convo.workspaces.search({
  keyword: "clinic",
  lat: 22.7196,
  lng: 75.8577,
  maxKm: 25,
});

// 6) Check live token balance
const usage = await convo.usage.getBalance();
console.log("Remaining tokens:", usage.tokenBalance);
```

## Token Pricing

| Endpoint | Cost |
| --- | --- |
| `messages.send` | **1 token** |
| `workspaces.sendMessage` / `replyAsWorkspace` | **1 token** |
| `calls.initiate` | **5 tokens** |
| `workspaces.search` | **Free (0 tokens)** |
| `usage.getBalance` | **Free (0 tokens)** |

Get API keys and token packs from the **Convo Developer Console** at `/developers`.
