import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { api } from '../api/client';
import type { Invoice, InvoiceFilter, Lease, LeaseDetail, Page } from '../api/types';

// Creating or ending a lease changes unit vacancy and invoices too, so those caches
// are invalidated along with the leases.
function useInvalidateLeaseData() {
  const queryClient = useQueryClient();
  return () =>
    Promise.all(
      [['leases'], ['invoices'], ['properties']].map(queryKey => queryClient.invalidateQueries({ queryKey })),
    );
}

/** Managers get the leases they manage; tenants get their own. Same endpoint. */
export function useLeases() {
  return useQuery({ queryKey: ['leases'], queryFn: () => api<Page<Lease>>('GET', '/api/leases?size=100') });
}

export function useLease(id: number) {
  return useQuery({ queryKey: ['leases', id], queryFn: () => api<LeaseDetail>('GET', `/api/leases/${id}`) });
}

export interface NewLease {
  unitId: number;
  tenantEmail: string;
  startDate: string;
  termMonths: number;
  installments: number;
  totalRent?: string;
  securityDeposit?: string;
}

export function useCreateLease() {
  const invalidate = useInvalidateLeaseData();
  return useMutation({
    mutationFn: (input: NewLease) => api<LeaseDetail>('POST', '/api/leases', input),
    onSuccess: invalidate,
  });
}

export function useTerminateLease() {
  const invalidate = useInvalidateLeaseData();
  return useMutation({
    mutationFn: (id: number) => api<LeaseDetail>('POST', `/api/leases/${id}/terminate`),
    onSuccess: invalidate,
  });
}

export function useInvoices(filter: InvoiceFilter, page: number) {
  return useQuery({
    queryKey: ['invoices', filter, page],
    queryFn: () => api<Page<Invoice>>('GET', `/api/invoices?filter=${filter}&page=${page}&size=20`),
  });
}

export function useMarkPaid() {
  const invalidate = useInvalidateLeaseData();
  return useMutation({
    mutationFn: ({ id, reference }: { id: number; reference: string }) =>
      api<Invoice>('POST', `/api/invoices/${id}/mark-paid`, { reference }),
    onSuccess: invalidate,
  });
}

export function describeInvoice(invoice: Invoice, installments?: number): string {
  if (invoice.type === 'DEPOSIT') return 'Security deposit';
  return installments ? `Rent ${invoice.sequenceNo} of ${installments}` : `Rent payment ${invoice.sequenceNo}`;
}
