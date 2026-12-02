// Where the login token lives in the browser, and who needs to know when it changes.
//
// localStorage keeps the user logged in across page reloads and tabs. The trade-off:
// any JavaScript running on this page can read it, so a cross-site scripting (XSS) bug
// would let an attacker steal the token. The alternative, an httpOnly cookie, hides the
// token from JavaScript but brings back CSRF, which the API currently avoids by not using
// cookies. docs/06-frontend.md discusses this.

const KEY = 'leaseledger.token';

type Listener = (token: string | null) => void;
const listeners = new Set<Listener>();

export function getToken(): string | null {
  try {
    return localStorage.getItem(KEY);
  } catch {
    return null;
  }
}

export function setToken(token: string | null): void {
  try {
    if (token) localStorage.setItem(KEY, token);
    else localStorage.removeItem(KEY);
  } catch {
    // Storage blocked (private mode, strict settings): the session lasts until reload.
  }
  listeners.forEach(listener => listener(token));
}

/** Lets the auth context react when the API client drops an expired token. */
export function onTokenChange(listener: Listener): () => void {
  listeners.add(listener);
  return () => listeners.delete(listener);
}
