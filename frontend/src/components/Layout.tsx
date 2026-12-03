import { NavLink, Outlet } from 'react-router-dom';
import { useAuth } from '../auth/AuthContext';

export function Layout() {
  const { user, logout } = useAuth();

  return (
    <div className="app">
      <header className="topbar">
        <span className="brand">LeaseLedger</span>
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
      </header>
      <main className="content">
        <Outlet />
      </main>
    </div>
  );
}
