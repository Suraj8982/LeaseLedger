import type { ReactNode } from 'react';
import { Navigate, useLocation } from 'react-router-dom';
import type { Role } from '../api/types';
import { useAuth } from './AuthContext';

/**
 * Shows its children only to a logged-in user with the right role.
 *
 * This is for the user's convenience, not for security. Anyone can edit this code in
 * their browser and see a hidden page, but every request that page makes still goes to
 * the API, which checks the token and the role itself. The server is the real gate.
 */
export function RequireAuth({ role, children }: { role?: Role; children: ReactNode }) {
  const { user, loading } = useAuth();
  const location = useLocation();

  if (loading) return <p className="muted center">Loading…</p>;
  if (!user) return <Navigate to="/login" replace state={{ from: location.pathname }} />;
  if (role && user.role !== role) return <Navigate to="/home" replace />;
  return <>{children}</>;
}
