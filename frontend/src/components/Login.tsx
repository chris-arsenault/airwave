import { useState } from "react";
import type { useAuth } from "../hooks/useAuth";

type AuthApi = ReturnType<typeof useAuth>;

export function Login({ authActions }: AuthApi) {
  const [error, setError] = useState("");

  return (
    <div className="login-screen">
      <div className="login-card">
        <h1 className="login-title">Airwave</h1>
        <button type="button" onClick={() => authActions.signIn(setError)}>
          Sign in
        </button>
        {error && <p className="login-error">{error}</p>}
      </div>
    </div>
  );
}
