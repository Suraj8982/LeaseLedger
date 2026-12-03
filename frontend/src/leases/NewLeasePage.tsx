import { useState, type FormEvent } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { ApiError } from '../api/client';
import { Field } from '../components/Field';
import { formatAed } from '../format';
import { useProperties, useUnits } from '../properties/api';
import { useCreateLease } from './api';

const TERMS = [6, 12, 24];
/** Payment counts that divide a term evenly; the API rejects any other. */
const installmentOptions = (term: number) => [1, 2, 3, 4, 6, 12, 24].filter(n => n <= term && term % n === 0);

function today(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

export function NewLeasePage() {
  const navigate = useNavigate();
  const properties = useProperties();
  const [propertyId, setPropertyId] = useState<number | null>(null);
  const units = useUnits(propertyId ?? 0, propertyId !== null);
  const create = useCreateLease();

  const [unitId, setUnitId] = useState<number | null>(null);
  const [tenantEmail, setTenantEmail] = useState('');
  const [startDate, setStartDate] = useState(today);
  const [termMonths, setTermMonths] = useState(12);
  const [installments, setInstallments] = useState(4);
  const [securityDeposit, setSecurityDeposit] = useState('');

  const vacantUnits = propertyId ? (units.data ?? []).filter(u => u.status === 'VACANT') : [];
  const unit = vacantUnits.find(u => u.id === unitId);
  const fieldErrors = create.error instanceof ApiError ? create.error.fieldErrors : {};

  function changeTerm(term: number) {
    setTermMonths(term);
    if (!installmentOptions(term).includes(installments)) setInstallments(1);
  }

  function submit(event: FormEvent) {
    event.preventDefault();
    if (!unitId) return;
    create.mutate(
      { unitId, tenantEmail, startDate, termMonths, installments, securityDeposit: securityDeposit || undefined },
      { onSuccess: result => navigate(`/leases/${result.lease.id}`) },
    );
  }

  return (
    <section>
      <p><Link to="/leases">← Leases</Link></p>
      <h1>New lease</h1>
      <form className="card form-grid" onSubmit={submit}>
        <div className="field">
          <label htmlFor="property">Property</label>
          <select id="property" required value={propertyId ?? ''}
                  onChange={e => { setPropertyId(Number(e.target.value) || null); setUnitId(null); }}>
            <option value="">Choose a property</option>
            {properties.data?.items.map(p => (
              <option key={p.id} value={p.id}>{p.name} ({p.vacantUnitCount} vacant)</option>
            ))}
          </select>
        </div>
        <div className="field">
          <label htmlFor="unit">Vacant unit</label>
          <select id="unit" required value={unitId ?? ''} disabled={!propertyId}
                  onChange={e => setUnitId(Number(e.target.value) || null)}>
            <option value="">{propertyId && vacantUnits.length === 0 ? 'No vacant units' : 'Choose a unit'}</option>
            {vacantUnits.map(u => (
              <option key={u.id} value={u.id}>{u.unitNumber} · {formatAed(u.monthlyRent)} a month</option>
            ))}
          </select>
        </div>
        <Field label="Tenant's email (they must have a tenant account)" name="tenantEmail" type="email" required
               value={tenantEmail} onChange={e => setTenantEmail(e.target.value)} error={fieldErrors.tenantEmail} />
        <Field label="Start date" name="startDate" type="date" required
               value={startDate} onChange={e => setStartDate(e.target.value)} error={fieldErrors.startDate} />
        <div className="field">
          <label htmlFor="term">Term</label>
          <select id="term" value={termMonths} onChange={e => changeTerm(Number(e.target.value))}>
            {TERMS.map(t => <option key={t} value={t}>{t} months</option>)}
          </select>
        </div>
        <div className="field">
          <label htmlFor="installments">Number of payments</label>
          <select id="installments" value={installments} onChange={e => setInstallments(Number(e.target.value))}>
            {installmentOptions(termMonths).map(n => <option key={n} value={n}>{n}</option>)}
          </select>
        </div>
        <Field label="Security deposit (AED, optional)" name="securityDeposit" inputMode="decimal"
               placeholder="5000.00" value={securityDeposit} onChange={e => setSecurityDeposit(e.target.value)}
               error={fieldErrors.securityDeposit} />

        {unit && (
          <p className="span muted">
            Total rent {formatAed(unit.monthlyRent * termMonths)}, in {installments} payment{installments === 1 ? '' : 's'}.
            The server works out the exact amounts and due dates.
          </p>
        )}
        {create.error && !Object.keys(fieldErrors).length && <p className="error span">{create.error.message}</p>}
        <div className="actions span">
          <button type="submit" disabled={create.isPending || !unitId}>
            {create.isPending ? 'Creating…' : 'Create lease'}
          </button>
        </div>
      </form>
    </section>
  );
}
