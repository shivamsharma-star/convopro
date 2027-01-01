"use client";

import React, { createContext, useCallback, useContext, useEffect, useRef, useState } from "react";
import { API_BASE_URL } from "@/lib/config";

export const GOOGLE_WEB_CLIENT_ID =
  process.env.NEXT_PUBLIC_GOOGLE_CLIENT_ID ||
  "253314169385-86513f44rf7eifpvv9o4l33lta0fl8ud.apps.googleusercontent.com";

export interface GoogleUserInfo {
  credential: string;
  email: string;
  name: string;
  picture?: string;
}

interface GoogleAuthState {
  user: GoogleUserInfo | null;
  isAdmin: boolean;
  adminRole: string | null;
  hasHiddenPassword: boolean;
  checkingAdmin: boolean;
  gsiReady: boolean;
  signOut: () => void;
  renderSignInButton: (el: HTMLElement | null) => void;
  recheckAdmin: () => Promise<void>;
}

const GoogleAuthContext = createContext<GoogleAuthState>({
  user: null,
  isAdmin: false,
  adminRole: null,
  hasHiddenPassword: false,
  checkingAdmin: false,
  gsiReady: false,
  signOut: () => {},
  renderSignInButton: () => {},
  recheckAdmin: async () => {},
});

declare global {
  interface Window {
    google?: any;
  }
}

function decodeJwtPayload(token: string): any | null {
  try {
    const part = token.split(".")[1];
    if (!part) return null;
    const base64 = part.replace(/-/g, "+").replace(/_/g, "/");
    const padded = base64.padEnd(base64.length + ((4 - (base64.length % 4)) % 4), "=");
    return JSON.parse(atob(padded));
  } catch {
    return null;
  }
}

const STORAGE_KEY = "convo_web_google_user";

export function GoogleAuthProvider({ children }: { children: React.ReactNode }) {
  const [user, setUser] = useState<GoogleUserInfo | null>(null);
  const [isAdmin, setIsAdmin] = useState(false);
  const [adminRole, setAdminRole] = useState<string | null>(null);
  const [hasHiddenPassword, setHasHiddenPassword] = useState(false);
  const [checkingAdmin, setCheckingAdmin] = useState(false);
  const [gsiReady, setGsiReady] = useState(false);
  const initializedRef = useRef(false);

  const checkAdminOnServer = useCallback(async (u: GoogleUserInfo) => {
    setCheckingAdmin(true);
    try {
      const res = await fetch(`${API_BASE_URL}/admin/check`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ googleCredential: u.credential }),
      });
      if (!res.ok) {
        setIsAdmin(false);
        return;
      }
      const data = await res.json();
      setIsAdmin(data.isAdmin === true);
      setAdminRole(data.role || null);
      setHasHiddenPassword(data.hasHiddenPassword === true);
    } catch {
      setIsAdmin(false);
    } finally {
      setCheckingAdmin(false);
    }
  }, []);

  const handleCredential = useCallback(
    async (response: { credential?: string }) => {
      const token = response?.credential;
      if (!token) return;
      const payload = decodeJwtPayload(token);
      if (!payload?.email) return;
      const info: GoogleUserInfo = {
        credential: token,
        email: String(payload.email).toLowerCase(),
        name: String(payload.name || payload.email),
        picture: payload.picture ? String(payload.picture) : undefined,
      };
      setUser(info);
      try {
        sessionStorage.setItem(STORAGE_KEY, JSON.stringify(info));
      } catch {}
      await checkAdminOnServer(info);
    },
    [checkAdminOnServer]
  );

  // Restore saved Google session on mount (if token not expired).
  useEffect(() => {
    try {
      const raw = sessionStorage.getItem(STORAGE_KEY);
      if (raw) {
        const parsed: GoogleUserInfo = JSON.parse(raw);
        const payload = decodeJwtPayload(parsed.credential);
        const expMs = payload?.exp ? Number(payload.exp) * 1000 : 0;
        if (parsed.credential && expMs > Date.now() + 30_000) {
          setUser(parsed);
          checkAdminOnServer(parsed);
        } else {
          sessionStorage.removeItem(STORAGE_KEY);
        }
      }
    } catch {}
  }, [checkAdminOnServer]);

  // Load Google Identity Services script & trigger One-Tap automatically when signed out!
  useEffect(() => {
    if (typeof window === "undefined") return;

    function initGsi() {
      if (!window.google?.accounts?.id || initializedRef.current) return;
      initializedRef.current = true;
      window.google.accounts.id.initialize({
        client_id: GOOGLE_WEB_CLIENT_ID,
        callback: handleCredential,
        auto_select: false,
        cancel_on_tap_outside: true,
      });
      setGsiReady(true);
      if (!sessionStorage.getItem(STORAGE_KEY)) {
        try {
          window.google.accounts.id.prompt();
        } catch {}
      }
    }

    if (window.google?.accounts?.id) {
      initGsi();
      return;
    }

    const existing = document.getElementById("google-gsi-client");
    if (existing) {
      existing.addEventListener("load", initGsi);
      return;
    }
    const script = document.createElement("script");
    script.id = "google-gsi-client";
    script.src = "https://accounts.google.com/gsi/client";
    script.async = true;
    script.defer = true;
    script.onload = initGsi;
    document.head.appendChild(script);
  }, [handleCredential]);

  const renderSignInButton = useCallback(
    (el: HTMLElement | null) => {
      if (!el || !gsiReady || !window.google?.accounts?.id) return;
      el.innerHTML = "";
      window.google.accounts.id.renderButton(el, {
        theme: "filled_black",
        size: "medium",
        shape: "pill",
        text: "signin_with",
      });
    },
    [gsiReady]
  );

  const signOut = useCallback(() => {
    setUser(null);
    setIsAdmin(false);
    setAdminRole(null);
    setHasHiddenPassword(false);
    try {
      sessionStorage.removeItem(STORAGE_KEY);
      window.google?.accounts?.id?.disableAutoSelect();
    } catch {}
  }, []);

  const recheckAdmin = useCallback(async () => {
    if (user) await checkAdminOnServer(user);
  }, [user, checkAdminOnServer]);

  return (
    <GoogleAuthContext.Provider
      value={{
        user,
        isAdmin,
        adminRole,
        hasHiddenPassword,
        checkingAdmin,
        gsiReady,
        signOut,
        renderSignInButton,
        recheckAdmin,
      }}
    >
      {children}
    </GoogleAuthContext.Provider>
  );
}

export function useGoogleAuth() {
  return useContext(GoogleAuthContext);
}

export function GoogleSignInButton() {
  const { renderSignInButton, gsiReady } = useGoogleAuth();
  const ref = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (gsiReady && ref.current) {
      renderSignInButton(ref.current);
    }
  }, [gsiReady, renderSignInButton]);

  return <div ref={ref} className="inline-flex min-h-[36px] items-center" />;
}
