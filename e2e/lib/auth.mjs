/**
 * Test-user token for remote E2E runs.
 *
 * Prefer an already minted token (`E2E_TOKEN`). Otherwise sign in with the
 * dedicated staging user (`E2E_API_KEY`, `E2E_EMAIL`, `E2E_PASSWORD`).
 * Returns null when no credentials are configured so local runs stay
 * auth-disabled.
 */
export async function testUserToken() {
  if (process.env.E2E_TOKEN) {
    return process.env.E2E_TOKEN;
  }

  const apiKey = process.env.E2E_API_KEY;
  const email = process.env.E2E_EMAIL;
  const password = process.env.E2E_PASSWORD;
  if (!apiKey || !email || !password) {
    return null;
  }

  const response = await fetch(
    `https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=${apiKey}`,
    {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ email, password, returnSecureToken: true }),
    },
  );
  const body = await response.json().catch(() => ({}));
  if (!response.ok || !body.idToken) {
    throw new Error(
      `Identity Platform sign-in failed: ${response.status} ${body.error?.message ?? ""}`,
    );
  }
  return body.idToken;
}
