import { Link, useParams } from 'react-router-dom';
import { useAuth } from '../auth/AuthContext';
import { StatusBadge } from '../components/StatusBadge';
import { formatAed, formatDate } from '../format';
import { usePaymentsConfig } from '../payments/api';
import { describeInvoice, useLease, useTerminateLease } from './api';
import { InvoiceRow } from './InvoiceRow';

/** Shared by both roles: the server returns the lease only to its manager or its tenant. */
export function LeaseDetailPage() {
  const leaseId = Number(useParams().leaseId);
  const { user } = useAuth();
  const isManager = user?.role === 'MANAGER';
  const detail = useLease(leaseId);
  const terminate = useTerminateLease();
  const payments = usePaymentsConfig();
  const canPayOnline = !isManager && payments.data?.onlinePaymentsEnabled === true;

  if (detail.isPending) return <p className="muted">Loading…</p>;
  if (detail.error) return <p className="error">{detail.error.message}</p>;

  const { lease, invoices } = detail.data;
  const live = invoices.filter(i => i.status !== 'CANCELLED');
  const paid = live.filter(i => i.status === 'PAID').reduce((sum, i) => sum + i.amount, 0);
  const outstanding = live.filter(i => i.status === 'PENDING').reduce((sum, i) => sum + i.amount, 0);
  const overdue = invoices.filter(i => i.overdue).reduce((sum, i) => sum + i.amount, 0);

  function end() {
    if (!confirm('End this lease today? Payments not yet due will be cancelled and the unit freed.')) return;
    terminate.mutate(leaseId);
  }

  return (
    <section>
      <p><Link to={isManager ? '/leases' : '/my-leases'}>← {isManager ? 'Leases' : 'My leases'}</Link></p>
      <div className="page-head">
        <div>
          <h1>Unit {lease.unitNumber}, {lease.propertyName}</h1>
          <p className="muted">
            {isManager ? `${lease.tenantName} · ${lease.tenantEmail} · ` : ''}
            {formatDate(lease.startDate)} to {formatDate(lease.endDate)} · <StatusBadge status={lease.status} />
            {lease.terminatedOn && ` on ${formatDate(lease.terminatedOn)}`}
          </p>
        </div>
        {isManager && lease.status === 'ACTIVE' && (
          <button className="danger" onClick={end} disabled={terminate.isPending}>End lease early</button>
        )}
        {!isManager && lease.status === 'ACTIVE' && (
          <Link className="button" to={`/maintenance/new?lease=${lease.id}`}>Report a problem</Link>
        )}
      </div>
      {terminate.error && <p className="error">{terminate.error.message}</p>}

      <div className="stats">
        <div className="stat"><span>Total rent</span><strong>{formatAed(lease.totalRent)}</strong></div>
        <div className="stat"><span>Paid</span><strong>{formatAed(paid)}</strong></div>
        <div className="stat"><span>Outstanding</span><strong>{formatAed(outstanding)}</strong></div>
        <div className={`stat${overdue > 0 ? ' stat-alert' : ''}`}><span>Overdue</span><strong>{formatAed(overdue)}</strong></div>
      </div>

      <h2>Payment schedule</h2>
      <table>
        <thead>
          <tr>
            <th>Payment</th>
            <th>Due</th>
            <th className="num">Amount</th>
            <th>Status</th>
            <th />
          </tr>
        </thead>
        <tbody>
          {invoices.map(i => (
            <InvoiceRow key={i.id} invoice={i} label={describeInvoice(i, lease.installments)}
                        canRecordPayment={isManager} canPayOnline={canPayOnline} />
          ))}
        </tbody>
      </table>
    </section>
  );
}
