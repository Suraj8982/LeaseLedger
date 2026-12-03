import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { api } from '../api/client';
import type { Page, Property, PropertySummary, Unit, UnitStatus } from '../api/types';

// React Query keeps server data in a cache, keyed by these arrays. After a change, the
// affected keys are "invalidated" and refetched, so every screen showing them updates.
const keys = {
  list: ['properties'] as const,
  one: (id: number) => ['properties', id] as const,
  units: (id: number) => ['properties', id, 'units'] as const,
};

export function useProperties() {
  return useQuery({
    queryKey: keys.list,
    queryFn: () => api<Page<PropertySummary>>('GET', '/api/properties?size=100'),
  });
}

export function useProperty(id: number) {
  return useQuery({ queryKey: keys.one(id), queryFn: () => api<Property>('GET', `/api/properties/${id}`) });
}

export function useUnits(propertyId: number, enabled = true) {
  return useQuery({
    queryKey: keys.units(propertyId),
    queryFn: () => api<Unit[]>('GET', `/api/properties/${propertyId}/units`),
    enabled,
  });
}

export interface PropertyInput {
  name: string;
  address: string;
  city: string;
}

export function useCreateProperty() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (input: PropertyInput) => api<Property>('POST', '/api/properties', input),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: keys.list }),
  });
}

export function useDeleteProperty() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (id: number) => api<void>('DELETE', `/api/properties/${id}`),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: keys.list }),
  });
}

export interface UnitInput {
  unitNumber: string;
  bedrooms: number;
  monthlyRent: string;
  status?: UnitStatus;
}

export function useAddUnit(propertyId: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (input: UnitInput) => api<Unit>('POST', `/api/properties/${propertyId}/units`, input),
    // The unit list changes, and so do the counts on the properties list.
    onSuccess: () => queryClient.invalidateQueries({ queryKey: keys.list }),
  });
}

export function useDeleteUnit(propertyId: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (unitId: number) => api<void>('DELETE', `/api/properties/${propertyId}/units/${unitId}`),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: keys.list }),
  });
}
