import { Link } from 'react-router-dom';
import { StatusBadge } from '../components/StatusBadge';
import { formatAed, formatDate } from '../format';
import { useLeases } from './api';

export function LeasesPage() {
  const leases = useLeases();

  return (
    <section>
      <div className="page-head">
        <h1>Leases</h1>
        <Link className="button" to="/leases/new">New lease</Link>
      </div>
      {leases.isPending && <p className="muted">Loading…</p>}
      {leases.error && <p className="error">{leases.error.message}</p>}
      {leases.data && leases.data.items.length === 0 && (
        <p className="empty">No leases yet. Add units to a property, then create a lease for a tenant.</p>
      )}
      {leases.data && leases.data.items.length > 0 && (
        <table>
          <thead>
            <tr>
              <th>Unit</th>
              <th>Tenant</th>
              <th>Term</th>
              <th className="num">Rent</th>
              <th>Status</th>
            </tr>
          </thead>
          <tbody>
            {leases.data.items.map(l => (
              <tr key={l.id}>
                <td><Link to={`/leases/${l.id}`}>{l.unitNumber}, {l.propertyName}</Link></td>
                <td>{l.tenantName}</td>
                <td>{formatDate(l.startDate)} – {formatDate(l.endDate)}</td>
                <td className="num">{formatAed(l.totalRent)}</td>
                <td><StatusBadge status={l.status} /></td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </section>
  );
}
