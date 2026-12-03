import { useState } from 'react';
import { Link } from 'react-router-dom';
import type { MaintenanceStatus } from '../api/types';
import { useAuth } from '../auth/AuthContext';
import { StatusBadge } from '../components/StatusBadge';
import { useMaintenanceList } from './api';

const FILTERS: { value: MaintenanceStatus | 'ALL'; label: string }[] = [
  { value: 'OPEN', label: 'Open' },
  { value: 'IN_PROGRESS', label: 'In progress' },
  { value: 'RESOLVED', label: 'Resolved' },
  { value: 'CANCELLED', label: 'Cancelled' },
  { value: 'ALL', label: 'All' },
];

export function MaintenanceListPage() {
  const { user } = useAuth();
  const isTenant = user?.role === 'TENANT';
  const [filter, setFilter] = useState<MaintenanceStatus | 'ALL'>(isTenant ? 'ALL' : 'OPEN');
  const requests = useMaintenanceList(filter);

  return (
    <section>
      <div className="page-head">
        <h1>Maintenance</h1>
        {isTenant && <Link className="button" to="/maintenance/new">Report a problem</Link>}
      </div>
      <div className="tabs" role="tablist">
        {FILTERS.map(f => (
          <button key={f.value} role="tab" aria-selected={filter === f.value}
                  className={filter === f.value ? 'tab active' : 'tab'} onClick={() => setFilter(f.value)}>
            {f.label}
          </button>
        ))}
      </div>

      {requests.isPending && <p className="muted">Loading…</p>}
      {requests.error && <p className="error">{requests.error.message}</p>}
      {requests.data && requests.data.items.length === 0 && <p className="empty">No requests here.</p>}
      {requests.data && requests.data.items.length > 0 && (
        <table>
          <thead>
            <tr>
              <th>Problem</th>
              <th>Unit</th>
              {!isTenant && <th>Tenant</th>}
              <th>Priority</th>
              <th>Status</th>
            </tr>
          </thead>
          <tbody>
            {requests.data.items.map(r => (
              <tr key={r.id}>
                <td><Link to={`/maintenance/${r.id}`}>{r.title}</Link></td>
                <td>{r.unitNumber}, {r.propertyName}</td>
                {!isTenant && <td>{r.tenantName}</td>}
                <td><StatusBadge status={r.priority} /></td>
                <td><StatusBadge status={r.status} /></td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </section>
  );
}
