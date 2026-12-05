import { useState } from 'react';
import { Link } from 'react-router-dom';
import type { InvoiceFilter } from '../api/types';
import { useAuth } from '../auth/AuthContext';
import { Pager } from '../components/Pager';
import { usePaymentsConfig } from '../payments/api';
import { describeInvoice, useInvoices } from './api';
import { InvoiceRow } from './InvoiceRow';

const FILTERS: { value: InvoiceFilter; label: string }[] = [
  { value: 'OVERDUE', label: 'Overdue' },
  { value: 'PENDING', label: 'To pay' },
  { value: 'PAID', label: 'Paid' },
  { value: 'CANCELLED', label: 'Cancelled' },
  { value: 'ALL', label: 'All' },
];

/** Managers see every invoice on their leases; tenants see only their own. Same endpoint. */
export function InvoicesPage() {
  const { user } = useAuth();
  const isManager = user?.role === 'MANAGER';
  const [filter, setFilter] = useState<InvoiceFilter>('OVERDUE');
  const [page, setPage] = useState(0);
  const invoices = useInvoices(filter, page);
  const payments = usePaymentsConfig();
  const canPayOnline = !isManager && payments.data?.onlinePaymentsEnabled === true;

  return (
    <section>
      <h1>{isManager ? 'Payments' : 'My payments'}</h1>
      <div className="tabs" role="tablist">
        {FILTERS.map(f => (
          <button key={f.value} role="tab" aria-selected={filter === f.value}
                  className={filter === f.value ? 'tab active' : 'tab'}
                  onClick={() => { setFilter(f.value); setPage(0); }}>
            {f.label}
          </button>
        ))}
      </div>

      {invoices.isPending && <p className="muted">Loading…</p>}
      {invoices.error && <p className="error">{invoices.error.message}</p>}
      {invoices.data && invoices.data.items.length === 0 && <p className="empty">Nothing here.</p>}
      {invoices.data && invoices.data.items.length > 0 && (
        <>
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
              {invoices.data.items.map(i => (
                <InvoiceRow key={i.id} invoice={i} label={describeInvoice(i)} canRecordPayment={isManager} canPayOnline={canPayOnline}
                            leaseLink={<Link to={`/leases/${i.leaseId}`}>View lease</Link>} />
              ))}
            </tbody>
          </table>
          <Pager page={page} totalPages={invoices.data.totalPages} onChange={setPage} />
        </>
      )}
    </section>
  );
}
