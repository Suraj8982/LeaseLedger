import { useQuery } from '@tanstack/react-query';
import { api } from '../api/client';
import type { Lease, Page } from '../api/types';
import { formatAed, formatDate } from '../format';

// A first version of the tenant portal. The next part of this milestone adds each
// lease's payment schedule and maintenance requests.
export function MyLeasesPage() {
  // Same endpoint the manager uses; the server returns only this tenant's leases.
  const leases = useQuery({ queryKey: ['leases'], queryFn: () => api<Page<Lease>>('GET', '/api/leases') });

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
          <h2>Unit {l.unitNumber}, {l.propertyName}</h2>
          <p className="muted">
            {formatDate(l.startDate)} to {formatDate(l.endDate)} ·{' '}
            <span className={`status status-${l.status.toLowerCase()}`}>{l.status.toLowerCase()}</span>
          </p>
          <p>{formatAed(l.totalRent)} in {l.installments} payment{l.installments === 1 ? '' : 's'}</p>
        </article>
      ))}
    </section>
  );
}
