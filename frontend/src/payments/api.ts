import { useMutation, useQuery } from '@tanstack/react-query';
import { api } from '../api/client';
import type { Invoice } from '../api/types';

/** Whether the server has a payment provider configured; decides if "Pay online" appears. */
export function usePaymentsConfig() {
  return useQuery({
    queryKey: ['payments', 'config'],
    queryFn: () => api<{ onlinePaymentsEnabled: boolean }>('GET', '/api/payments/config'),
    staleTime: 5 * 60 * 1000,
  });
}

/**
 * Asks the API for a payment page and sends the browser there. The tenant types their
 * card on the provider's page, never in this app.
 */
export function useStartCheckout() {
  return useMutation({
    mutationFn: (invoiceId: number) =>
      api<{ checkoutUrl: string }>('POST', `/api/invoices/${invoiceId}/checkout`),
    onSuccess: ({ checkoutUrl }) => window.location.assign(checkoutUrl),
  });
}

/**
 * One invoice. While `waitingForPayment` is true it is fetched again every 2 seconds:
 * after paying, the browser usually comes back before the provider's webhook has
 * reached the API, so "paid" can take a few seconds to appear.
 */
export function useInvoice(id: number, waitingForPayment: boolean) {
  return useQuery({
    queryKey: ['invoices', 'one', id],
    queryFn: () => api<Invoice>('GET', `/api/invoices/${id}`),
    refetchInterval: query => (waitingForPayment && query.state.data?.status === 'PENDING' ? 2000 : false),
  });
}
