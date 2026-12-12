import { describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen } from "@testing-library/react";
import { Login } from "./Login";

describe("Login", () => {
  it("sends people to the managed sign-in page", () => {
    const signIn = vi.fn();
    render(
      <Login
        auth={{ status: "signedOut", token: "", username: "" }}
        authActions={{ signIn, signOut: vi.fn() }}
      />
    );

    expect(screen.queryByLabelText(/password/i)).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Sign in" }));

    expect(signIn).toHaveBeenCalledTimes(1);
  });

  it("shows a sign-in error", () => {
    render(
      <Login
        auth={{ status: "signedOut", token: "", username: "" }}
        authActions={{
          signIn: (onError: (msg: string) => void) => onError("Missing sign-in configuration"),
          signOut: vi.fn(),
        }}
      />
    );

    fireEvent.click(screen.getByRole("button", { name: "Sign in" }));

    expect(screen.getByText("Missing sign-in configuration")).toBeInTheDocument();
  });
});
