import { Link } from 'react-router-dom';
import { StatusBadge } from '../components/StatusBadge';
import { useLeases } from '../leases/api';
import { formatAed, formatDate } from '../format';

export function MyLeasesPage() {
  // Same endpoint the manager uses; the server returns only this tenant's leases.
  const leases = useLeases();

  return (
    <section>
      <h1>My leases</h1>
      {leases.isPending && <p className="muted">Loading…</p>}
      {leases.error && <p className="error">{leases.error.message}</p>}
      {leases.data && leases.data.items.length === 0 && (
        <p className="empty">You have no leases yet. Your property manager adds you to a lease using your email.</p>
      )}
      {leases.data?.items.map(l => (
        <article key={l.id} className="card">
          <h2><Link to={`/leases/${l.id}`}>Unit {l.unitNumber}, {l.propertyName}</Link></h2>
          <p className="muted">
            {formatDate(l.startDate)} to {formatDate(l.endDate)} · <StatusBadge status={l.status} />
          </p>
          <p>{formatAed(l.totalRent)} in {l.installments} payment{l.installments === 1 ? '' : 's'} ·{' '}
            <Link to={`/leases/${l.id}`}>Payment schedule</Link></p>
        </article>
      ))}
    </section>
  );
}
