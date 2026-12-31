export const API_BASE_URL =
  process.env.NEXT_PUBLIC_CONVO_API_URL || "https://convopro.softmax.in";

export interface TokenPack {
  id: string;
  name: string;
  tokens: number;
  priceInr: number;
  priceUsd: number;
  description: string;
}

export const FALLBACK_PACKS: TokenPack[] = [
  {
    id: "starter",
    name: "Starter Pack",
    tokens: 5000,
    priceInr: 499,
    priceUsd: 6,
    description: "Ideal for websites & small org support widgets.",
  },
  {
    id: "growth",
    name: "Growth Pack",
    tokens: 25000,
    priceInr: 1999,
    priceUsd: 24,
    description: "Great for apps sending transactional Convo messages & calls.",
  },
  {
    id: "scale",
    name: "Scale Pack",
    tokens: 100000,
    priceInr: 5999,
    priceUsd: 72,
    description: "Built for gaming platforms, marketplaces & high-volume WebRTC.",
  },
  {
    id: "enterprise",
    name: "Enterprise Pack",
    tokens: 500000,
    priceInr: 19999,
    priceUsd: 240,
    description: "Custom SLA, priority delivery & dedicated workspace routing.",
  },
];
