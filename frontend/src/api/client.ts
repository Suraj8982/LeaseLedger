import { getToken, markSessionExpired, setToken } from '../auth/session';

const API_URL = import.meta.env.VITE_API_URL ?? 'http://localhost:8080';

/**
 * An error response from the API. The backend sends RFC 9457 problem details:
 * { status, title, detail, errors? }, where errors maps a form field to its message.
 */
export class ApiError extends Error {
  constructor(
    readonly status: number,
    message: string,
    readonly fieldErrors: Record<string, string> = {},
  ) {
    super(message);
  }
}

/** Whether the API server is up. False, rather than an error, while it is asleep or starting. */
export async function isApiAwake(): Promise<boolean> {
  try {
    return (await fetch(API_URL + '/actuator/health')).ok;
  } catch {
    return false;
  }
}

type Method = 'GET' | 'POST' | 'PUT' | 'DELETE';

/**
 * Every call to the API goes through here, so these rules live in one place:
 * the base URL, the token header, JSON in and out, and what an error looks like.
 */
export async function api<T>(method: Method, path: string, body?: unknown): Promise<T> {
  const headers: Record<string, string> = {};
  const token = getToken();
  if (token) headers.Authorization = `Bearer ${token}`;
  if (body !== undefined) headers['Content-Type'] = 'application/json';

  let response: Response;
  try {
    response = await fetch(API_URL + path, {
      method,
      headers,
      body: body === undefined ? undefined : JSON.stringify(body),
    });
  } catch {
    throw new ApiError(0, "Can't reach the server. It may still be waking up, so please try again in a minute.");
  }

  if (response.status === 401 && token) {
    // The token expired or the server's secret changed. Dropping it sends the user back
    // to the login page (see AuthContext) instead of showing errors on every screen.
    markSessionExpired();
    setToken(null);
    throw new ApiError(401, 'Your session has expired. Please log in again.');
  }

  if (!response.ok) {
    const problem = await response.json().catch(() => ({}));
    throw new ApiError(
      response.status,
      problem.detail ?? problem.title ?? `Request failed (${response.status})`,
      problem.errors ?? {},
    );
  }

  // 204 No Content (for example after a delete) has no body to parse.
  if (response.status === 204) return undefined as T;
  return response.json() as Promise<T>;
}
