import { Link, NavLink, Outlet } from 'react-router-dom';
import { useAuth } from '../auth/AuthContext';
import { ServerNotice } from './ServerNotice';

export function Layout() {
  const { user, loading, logout } = useAuth();

  return (
    <div className="app">
      <header className="topbar">
        <Link className="brand" to="/">LeaseLedger</Link>
        {user && (
          <nav>
            {user.role === 'MANAGER' && (
              <>
                <NavLink to="/properties">Properties</NavLink>
                <NavLink to="/leases">Leases</NavLink>
                <NavLink to="/payments">Payments</NavLink>
              </>
            )}
            {user.role === 'TENANT' && (
              <>
                <NavLink to="/my-leases">My leases</NavLink>
                <NavLink to="/payments">Payments</NavLink>
              </>
            )}
            <NavLink to="/maintenance">Maintenance</NavLink>
          </nav>
        )}
        {user && (
          <div className="who">
            <span>
              {user.fullName} <span className="badge">{user.role.toLowerCase()}</span>
            </span>
            <button className="link" onClick={logout}>
              Log out
            </button>
          </div>
        )}
        {!user && !loading && (
          <div className="who guest">
            <Link to="/login">Log in</Link>
            <Link to="/register">Create account</Link>
          </div>
        )}
      </header>
      <main className="content">
        {!user && <ServerNotice />}
        <Outlet />
      </main>
    </div>
  );
}
