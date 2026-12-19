import { beforeEach, describe, expect, it, vi } from "vitest";

const users = vi.hoisted(() => ({
  signinRedirectCallback: vi.fn(),
  signinRedirect: vi.fn(),
  signinSilent: vi.fn(),
  getUser: vi.fn(),
  removeUser: vi.fn(),
}));

vi.mock("oidc-client-ts", () => ({
  UserManager: class {
    constructor() {
      return users;
    }
  },
  WebStorageStateStore: class {},
}));

vi.mock("./config", () => ({
  config: {
    authIssuer: "https://cognito-idp.us-east-1.amazonaws.com/us-east-1_example",
    authDomain: "auth.example.com",
    cognitoClientId: "client-id",
  },
}));

import { loadUser, signIn } from "./auth";

describe("managed login", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    window.history.replaceState(null, "", "/");
  });

  it("finishes the sign-in redirect and returns to the saved path", async () => {
    const user = { state: "/library?q=jazz", access_token: "access-token" };
    users.signinRedirectCallback.mockResolvedValue(user);
    window.history.replaceState(null, "", "/?code=abc&state=xyz");

    await expect(loadUser()).resolves.toBe(user);

    expect(window.location.pathname).toBe("/library");
    expect(window.location.search).toBe("?q=jazz");
  });

  it("ignores a saved path that leaves the site", async () => {
    users.signinRedirectCallback.mockResolvedValue({ state: "https://elsewhere.example" });
    window.history.replaceState(null, "", "/?code=abc&state=xyz");

    await loadUser();

    expect(window.location.pathname).toBe("/");
    expect(window.location.search).toBe("");
  });

  it("renews an expired session through its refresh token", async () => {
    const renewed = { expired: false, access_token: "renewed" };
    users.getUser.mockResolvedValue({ expired: true });
    users.signinSilent.mockResolvedValue(renewed);

    await expect(loadUser()).resolves.toBe(renewed);
  });

  it("treats a failed renewal as signed out", async () => {
    users.getUser.mockResolvedValue({ expired: true });
    users.signinSilent.mockRejectedValue(new Error("invalid_grant"));

    await expect(loadUser()).resolves.toBeNull();
  });

  it("keeps the current path in the sign-in state", async () => {
    window.history.replaceState(null, "", "/playlists?id=4");

    await signIn();

    expect(users.signinRedirect).toHaveBeenCalledWith({ state: "/playlists?id=4" });
  });
});
