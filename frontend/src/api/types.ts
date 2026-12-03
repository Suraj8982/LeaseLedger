// The JSON shapes the API sends and receives. They mirror the backend's DTO records,
// so a change to a record on the server is a change here too.

export type Role = 'ADMIN' | 'MANAGER' | 'TENANT';

export interface AuthResponse {
  accessToken: string;
  tokenType: string;
  expiresInSeconds: number;
  userId: number;
  role: Role;
}

export interface User {
  id: number;
  email: string;
  fullName: string;
  role: Role;
}

export interface Page<T> {
  items: T[];
  page: number;
  size: number;
  totalItems: number;
  totalPages: number;
}

export interface PropertySummary {
  id: number;
  name: string;
  city: string;
  unitCount: number;
  vacantUnitCount: number;
}

export interface Property {
  id: number;
  name: string;
  address: string;
  city: string;
}

export type UnitStatus = 'VACANT' | 'OCCUPIED' | 'UNAVAILABLE';

export interface Unit {
  id: number;
  unitNumber: string;
  bedrooms: number;
  monthlyRent: number;
  status: UnitStatus;
}

export type LeaseStatus = 'ACTIVE' | 'TERMINATED' | 'ENDED';

export interface Lease {
  id: number;
  status: LeaseStatus;
  startDate: string;
  endDate: string;
  terminatedOn: string | null;
  totalRent: number;
  installments: number;
  securityDeposit: number;
  unitId: number;
  unitNumber: string;
  propertyName: string;
  tenantId: number;
  tenantName: string;
  tenantEmail: string;
}

export interface LeaseDetail {
  lease: Lease;
  invoices: Invoice[];
}

export type InvoiceType = 'RENT' | 'DEPOSIT';
export type InvoiceStatus = 'PENDING' | 'PAID' | 'CANCELLED';
/** The filters GET /api/invoices accepts. OVERDUE is computed by the server, not stored. */
export type InvoiceFilter = 'ALL' | 'PENDING' | 'OVERDUE' | 'PAID' | 'CANCELLED';

export interface Invoice {
  id: number;
  leaseId: number;
  type: InvoiceType;
  sequenceNo: number;
  dueDate: string;
  amount: number;
  status: InvoiceStatus;
  overdue: boolean;
  paidAt: string | null;
  paymentReference: string | null;
}

export type MaintenanceStatus = 'OPEN' | 'IN_PROGRESS' | 'RESOLVED' | 'CANCELLED';
export type MaintenancePriority = 'LOW' | 'MEDIUM' | 'HIGH' | 'URGENT';

export interface MaintenanceRequest {
  id: number;
  title: string;
  description: string;
  priority: MaintenancePriority;
  status: MaintenanceStatus;
  resolutionNote: string | null;
  createdAt: string;
  updatedAt: string;
  unitId: number;
  unitNumber: string;
  propertyName: string;
  tenantId: number;
  tenantName: string;
}

export interface Photo {
  id: number;
  contentType: string;
  sizeBytes: number;
  /** Signed S3 link, valid for 10 minutes. Refetch the request for a fresh one. */
  viewUrl: string;
}

export interface MaintenanceDetail {
  request: MaintenanceRequest;
  photos: Photo[];
}

export interface UploadUrl {
  objectKey: string;
  uploadUrl: string;
  contentType: string;
  expiresInSeconds: number;
}
