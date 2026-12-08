// Where the login token lives in the browser, and who needs to know when it changes.
//
// localStorage keeps the user logged in across page reloads and tabs. The trade-off:
// any JavaScript running on this page can read it, so a cross-site scripting (XSS) bug
// would let an attacker steal the token. The alternative, an httpOnly cookie, hides the
// token from JavaScript but brings back CSRF, which the API currently avoids by not using
// cookies. docs/06-frontend.md discusses this.

const KEY = 'leaseledger.token';
const EXPIRED_KEY = 'leaseledger.sessionExpired';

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
    if (token) {
      localStorage.setItem(KEY, token);
      sessionStorage.removeItem(EXPIRED_KEY); // a new session: the old expiry is no longer news
    } else {
      localStorage.removeItem(KEY);
    }
  } catch {
    // Storage blocked (private mode, strict settings): the session lasts until reload.
  }
  listeners.forEach(listener => listener(token));
}

// localStorage is shared by every tab, but a tab's own listeners only hear changes made in
// that tab. The browser fires "storage" in all the *other* tabs, so logging in or out in
// one reaches the rest. (key is null when the whole storage is cleared.)
window.addEventListener('storage', event => {
  if (event.storageArea === localStorage && (event.key === KEY || event.key === null)) {
    const token = getToken();
    listeners.forEach(listener => listener(token));
  }
});

/** Lets the auth context follow the token: login, logout, expiry, or a change in another tab. */
export function onTokenChange(listener: Listener): () => void {
  listeners.add(listener);
  return () => listeners.delete(listener);
}


/** Remembers, for the login page, that the user was logged out because their token stopped working. */
export function markSessionExpired(): void {
  try {
    sessionStorage.setItem(EXPIRED_KEY, '1');
  } catch {
    // Without storage the login page simply shows no explanation.
  }
}

/**
 * Whether the last session ended because the token stopped working. Reading does not
 * clear it: React runs effects twice in development to catch effects that are not safe
 * to repeat, and "read and clear" is exactly that kind. It is cleared by the next login.
 */
export function wasSessionExpired(): boolean {
  try {
    return sessionStorage.getItem(EXPIRED_KEY) !== null;
  } catch {
    return false;
  }
}
