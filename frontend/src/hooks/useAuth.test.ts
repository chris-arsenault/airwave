import { renderHook, waitFor } from "@testing-library/react";
import type { User } from "oidc-client-ts";
import { beforeEach, describe, expect, it, vi } from "vitest";

const authMocks = vi.hoisted(() => ({
  loadUser: vi.fn(),
  onUserChanged: vi.fn(() => vi.fn()),
  signIn: vi.fn(),
  signOut: vi.fn(),
}));

vi.mock("../auth", () => authMocks);
vi.mock("../config", () => ({
  config: { authRequired: true },
}));

import { useAuth } from "./useAuth";

describe("useAuth", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    authMocks.onUserChanged.mockReturnValue(vi.fn());
  });

  it("exposes the Cognito access token rather than the ID token", async () => {
    authMocks.loadUser.mockResolvedValue({
      access_token: "access-jwt",
      id_token: "id-jwt",
      profile: { preferred_username: "chris" },
    } as unknown as User);

    const { result } = renderHook(() => useAuth());

    await waitFor(() => expect(result.current.auth.status).toBe("signedIn"));
    expect(result.current.auth).toEqual({
      status: "signedIn",
      token: "access-jwt",
      username: "chris",
    });
  });

  it("stays signed out when no access token is present", async () => {
    authMocks.loadUser.mockResolvedValue({
      id_token: "id-jwt",
      profile: { preferred_username: "chris" },
    } as unknown as User);

    const { result } = renderHook(() => useAuth());

    await waitFor(() => expect(result.current.auth.status).toBe("signedOut"));
    expect(result.current.auth.token).toBe("");
  });
});
