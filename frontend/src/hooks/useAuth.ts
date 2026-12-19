import { useEffect, useState } from "react";
import type { User } from "oidc-client-ts";
import { loadUser, onUserChanged, signIn, signOut } from "../auth";
import { config } from "../config";

export type AuthState = {
  status: "loading" | "signedOut" | "signedIn";
  token: string;
  username: string;
};

const signedOutAuth: AuthState = { status: "signedOut", token: "", username: "" };

const getDisplayName = (user: User) => {
  const profile = user.profile as Record<string, unknown>;
  const name = [
    profile.name,
    profile.preferred_username,
    profile.email,
    profile["cognito:username"],
  ].find((value) => typeof value === "string" && value.length > 0);
  return typeof name === "string" ? name : "";
};

// The API receives the access token so the ALB can verify `ahara_apps`.
const authFor = (user: User | null): AuthState =>
  user?.access_token
    ? { status: "signedIn", token: user.access_token, username: getDisplayName(user) }
    : signedOutAuth;

export function useAuth() {
  // The LAN deployment runs without sign-in.
  const [auth, setAuth] = useState<AuthState>(
    config.authRequired ? { status: "loading", token: "", username: "" } : signedOutAuth
  );

  useEffect(() => {
    if (!config.authRequired) return;
    loadUser()
      .then((user) => setAuth(authFor(user)))
      .catch((error: unknown) => {
        console.error(error);
        setAuth(signedOutAuth);
      });
    return onUserChanged((user) => setAuth(authFor(user)));
  }, []);

  const handleSignIn = (onError: (msg: string) => void) => {
    onError("");
    signIn().catch((error: unknown) => onError((error as Error).message));
  };

  const handleSignOut = () => {
    setAuth(signedOutAuth);
    signOut().catch((error: unknown) => console.error(error));
  };

  return {
    auth,
    authActions: { signIn: handleSignIn, signOut: handleSignOut },
  };
}
