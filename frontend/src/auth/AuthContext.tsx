import { createContext, useContext, useEffect, useState, type ReactNode } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { api, ApiError } from '../api/client';
import type { AuthResponse, Role, User } from '../api/types';
import { getToken, onTokenChange, setToken } from './session';

interface AuthState {
  /** The logged-in user, or null when logged out. */
  user: User | null;
  /** True while the stored token is being checked on page load. */
  loading: boolean;
  login(email: string, password: string): Promise<void>;
  register(input: { email: string; password: string; fullName: string; role: Role }): Promise<void>;
  logout(): void;
}

const AuthContext = createContext<AuthState | null>(null);

export function AuthProvider({ children }: { children: ReactNode }) {
  const queryClient = useQueryClient();
  const [token, setTokenState] = useState(getToken);

  // Follow every token change, wherever it was made: here, in the API client when a token
  // expires, or in another tab.
  useEffect(
    () =>
      onTokenChange(newToken => {
        queryClient.clear(); // nothing cached from a previous user may leak into the next session
        setTokenState(newToken);
      }),
    [queryClient],
  );

  // Who am I? Asked only when there is a token. The token itself is not decoded here:
  // the server is the only one that can say whether it is still valid.
  const me = useQuery({
    queryKey: ['me', token],
    queryFn: () => api<User>('GET', '/api/users/me'),
    enabled: token !== null,
    // A clear "no" (401, 404) is final. No answer at all means the server is asleep or down,
    // which says nothing about the token: keep asking rather than treat it as logged out.
    retry: (_, error) => !(error instanceof ApiError && error.status >= 400 && error.status < 500),
    retryDelay: 5000,
  });

  function startSession(response: AuthResponse) {
    setToken(response.accessToken);
  }

  const value: AuthState = {
    user: token ? (me.data ?? null) : null,
    loading: token !== null && me.isPending,
    async login(email, password) {
      startSession(await api<AuthResponse>('POST', '/api/auth/login', { email, password }));
    },
    async register(input) {
      startSession(await api<AuthResponse>('POST', '/api/auth/register', input));
    },
    logout() {
      setToken(null);
    },
  };

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthState {
  const auth = useContext(AuthContext);
  if (!auth) throw new Error('useAuth must be used inside <AuthProvider>');
  return auth;
}
