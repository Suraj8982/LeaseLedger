import { useState, type FormEvent, type ReactNode } from 'react';
import type { Invoice } from '../api/types';
import { StatusBadge } from '../components/StatusBadge';
import { formatAed, formatDate } from '../format';
import { useStartCheckout } from '../payments/api';
import { useMarkPaid } from './api';

/**
 * One invoice as a table row. A manager can record a payment on a pending invoice:
 * the button opens a small inline form for the cheque or transfer reference.
 */
export function InvoiceRow({ invoice, label, canRecordPayment, canPayOnline = false, leaseLink }: {
  invoice: Invoice;
  label: string;
  canRecordPayment: boolean;
  /** Tenant, with online payments switched on. */
  canPayOnline?: boolean;
  leaseLink?: ReactNode;
}) {
  const markPaid = useMarkPaid();
  const checkout = useStartCheckout();
  const [paying, setPaying] = useState(false);
  const [reference, setReference] = useState('');

  function submit(event: FormEvent) {
    event.preventDefault();
    markPaid.mutate({ id: invoice.id, reference }, { onSuccess: () => setPaying(false) });
  }

  return (
    <tr>
      <td>{label}{leaseLink && <div className="muted small">{leaseLink}</div>}</td>
      <td>{formatDate(invoice.dueDate)}</td>
      <td className="num">{formatAed(invoice.amount)}</td>
      <td>
        <StatusBadge status={invoice.overdue ? 'OVERDUE' : invoice.status} />
        {invoice.paymentReference && <div className="muted small">{invoice.paymentReference}</div>}
      </td>
      <td className="num">
        {canRecordPayment && invoice.status === 'PENDING' && !paying && (
          <button className="link" onClick={() => setPaying(true)}>Record payment</button>
        )}
        {paying && (
          <form className="inline-form" onSubmit={submit}>
            <input aria-label="Payment reference" placeholder="Cheque no. (optional)" maxLength={100}
                   value={reference} onChange={e => setReference(e.target.value)} autoFocus />
            <button type="submit" disabled={markPaid.isPending}>Save</button>
            <button type="button" className="secondary" onClick={() => setPaying(false)}>Cancel</button>
          </form>
        )}
        {canPayOnline && invoice.status === 'PENDING' && (
          <button onClick={() => checkout.mutate(invoice.id)} disabled={checkout.isPending}>
            {checkout.isPending ? 'Opening…' : 'Pay online'}
          </button>
        )}
        {markPaid.error && <div className="error small">{markPaid.error.message}</div>}
        {checkout.error && <div className="error small">{checkout.error.message}</div>}
      </td>
    </tr>
  );
}
