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
