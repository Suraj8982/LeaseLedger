import { useEffect, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { formatAed } from '../format';
import { useInvoice, useStartCheckout } from './api';

/** How long to wait for the provider's confirmation before saying "it's taking a while". */
const PATIENCE_MS = 60_000;

/**
 * Where the payment provider sends the tenant back. The address alone proves nothing
 * (anyone can type ?outcome=success), so this page asks the API for the invoice's real
 * status, and keeps asking until the provider's webhook has been processed.
 */
export function PaymentResultPage() {
  const [params] = useSearchParams();
  const invoiceId = Number(params.get('invoice'));
  const cameBackPaid = params.get('outcome') === 'success';
  const invoice = useInvoice(invoiceId, cameBackPaid);
  const retry = useStartCheckout();
  const [slow, setSlow] = useState(false);

  useEffect(() => {
    const timer = setTimeout(() => setSlow(true), PATIENCE_MS);
    return () => clearTimeout(timer);
  }, []);

  if (invoice.isPending) return <p className="muted center">Checking your payment…</p>;
  if (invoice.error) return <p className="error center">{invoice.error.message}</p>;

  const { status, amount, leaseId, paymentReference } = invoice.data;
  const back = <Link to={`/leases/${leaseId}`}>Back to your lease</Link>;

  if (status === 'PAID') {
    return (
      <section className="auth-card">
        <h1>Payment received</h1>
        <p>
          {formatAed(amount)} has been paid.
          {/* Only card payments send a receipt email; a cheque recorded by the manager doesn't. */}
          {paymentReference?.startsWith('Card') && ' A receipt is on its way to your email.'}
        </p>
        {paymentReference && <p className="muted small">Reference: {paymentReference}</p>}
        <p>{back}</p>
      </section>
    );
  }

  if (cameBackPaid && status === 'PENDING') {
    return (
      <section className="auth-card">
        <h1>Confirming your payment…</h1>
        <p className="muted">
          {slow
            ? 'This is taking longer than usual. If you were charged, the payment will appear shortly; there is no need to pay again.'
            : 'Waiting for the payment provider to confirm. This usually takes a few seconds.'}
        </p>
        <p>{back}</p>
      </section>
    );
  }

  return (
    <section className="auth-card">
      <h1>{status === 'PENDING' ? 'Payment not completed' : 'This invoice can no longer be paid'}</h1>
      <p className="muted">
        {status === 'PENDING' ? `Nothing was charged. ${formatAed(amount)} is still due.` : `Its status is ${status.toLowerCase()}.`}
      </p>
      {status === 'PENDING' && (
        <button onClick={() => retry.mutate(invoiceId)} disabled={retry.isPending}>
          {retry.isPending ? 'Opening payment page…' : 'Try again'}
        </button>
      )}
      {retry.error && <p className="error">{retry.error.message}</p>}
      <p>{back}</p>
    </section>
  );
}
