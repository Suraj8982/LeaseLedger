import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { api, ApiError } from '../api/client';
import type { MaintenanceDetail, MaintenancePriority, MaintenanceRequest, MaintenanceStatus, Page, Photo, UploadUrl } from '../api/types';

export const PHOTO_TYPES = ['image/jpeg', 'image/png', 'image/webp'];
export const MAX_PHOTO_BYTES = 5 * 1024 * 1024;

function useInvalidateMaintenance() {
  const queryClient = useQueryClient();
  return () => queryClient.invalidateQueries({ queryKey: ['maintenance'] });
}

export function useMaintenanceList(status: MaintenanceStatus | 'ALL') {
  return useQuery({
    queryKey: ['maintenance', 'list', status],
    queryFn: () =>
      api<Page<MaintenanceRequest>>('GET', `/api/maintenance-requests?size=50${status === 'ALL' ? '' : `&status=${status}`}`),
  });
}

export function useMaintenance(id: number) {
  return useQuery({
    queryKey: ['maintenance', 'detail', id],
    queryFn: () => api<MaintenanceDetail>('GET', `/api/maintenance-requests/${id}`),
  });
}

export function useCreateMaintenance() {
  const invalidate = useInvalidateMaintenance();
  return useMutation({
    mutationFn: (input: { leaseId: number; title: string; description: string; priority: MaintenancePriority }) =>
      api<MaintenanceDetail>('POST', '/api/maintenance-requests', input),
    onSuccess: invalidate,
  });
}

export function useChangeStatus(id: number) {
  const invalidate = useInvalidateMaintenance();
  return useMutation({
    mutationFn: (change: { status: MaintenanceStatus; note?: string }) =>
      api<MaintenanceRequest>('POST', `/api/maintenance-requests/${id}/status`, change),
    onSuccess: invalidate,
  });
}

/**
 * The three-step upload from docs/04, now done by the browser:
 * 1. ask the API for a signed upload URL,
 * 2. PUT the file straight to S3 (no Authorization header: the signature is the permission),
 * 3. tell the API the file is there, so it can check it and record it.
 */
export function useUploadPhoto(requestId: number) {
  const invalidate = useInvalidateMaintenance();
  return useMutation({
    mutationFn: async (file: File): Promise<Photo> => {
      const upload = await api<UploadUrl>('POST', `/api/maintenance-requests/${requestId}/photos/upload-url`, {
        contentType: file.type,
      });
      let response: Response;
      try {
        response = await fetch(upload.uploadUrl, {
          method: 'PUT',
          headers: { 'Content-Type': upload.contentType },
          body: file,
        });
      } catch {
        // A CORS refusal from the bucket also lands here: the browser hides the details.
        throw new ApiError(0, 'Could not reach file storage. Check the bucket allows uploads from this site (CORS).');
      }
      if (!response.ok) throw new ApiError(response.status, `File storage refused the upload (${response.status})`);
      return api<Photo>('POST', `/api/maintenance-requests/${requestId}/photos`, { objectKey: upload.objectKey });
    },
    onSuccess: invalidate,
  });
}
