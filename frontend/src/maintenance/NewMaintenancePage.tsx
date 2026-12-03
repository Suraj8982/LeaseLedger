import { useState, type FormEvent } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import { ApiError } from '../api/client';
import type { MaintenancePriority } from '../api/types';
import { Field } from '../components/Field';
import { useLeases } from '../leases/api';
import { useCreateMaintenance } from './api';

const PRIORITIES: MaintenancePriority[] = ['LOW', 'MEDIUM', 'HIGH', 'URGENT'];

export function NewMaintenancePage() {
  const navigate = useNavigate();
  const [params] = useSearchParams();
  const leases = useLeases();
  const create = useCreateMaintenance();
  const activeLeases = (leases.data?.items ?? []).filter(l => l.status === 'ACTIVE');

  const [leaseId, setLeaseId] = useState<number | null>(Number(params.get('lease')) || null);
  const [title, setTitle] = useState('');
  const [description, setDescription] = useState('');
  const [priority, setPriority] = useState<MaintenancePriority>('MEDIUM');
  const fieldErrors = create.error instanceof ApiError ? create.error.fieldErrors : {};

  // With a single active lease there is nothing to choose.
  const chosenLease = leaseId ?? (activeLeases.length === 1 ? activeLeases[0].id : null);

  function submit(event: FormEvent) {
    event.preventDefault();
    if (!chosenLease) return;
    create.mutate(
      { leaseId: chosenLease, title, description, priority },
      // Straight to the new request, where photos can be added.
      { onSuccess: result => navigate(`/maintenance/${result.request.id}`) },
    );
  }

  if (leases.data && activeLeases.length === 0) {
    return <p className="empty">You need an active lease to report a problem.</p>;
  }

  return (
    <section>
      <p><Link to="/maintenance">← Maintenance</Link></p>
      <h1>Report a problem</h1>
      <form className="card stack" onSubmit={submit}>
        {activeLeases.length > 1 && (
          <div className="field">
            <label htmlFor="lease">Which home?</label>
            <select id="lease" required value={leaseId ?? ''} onChange={e => setLeaseId(Number(e.target.value) || null)}>
              <option value="">Choose</option>
              {activeLeases.map(l => <option key={l.id} value={l.id}>Unit {l.unitNumber}, {l.propertyName}</option>)}
            </select>
          </div>
        )}
        <Field label="What's wrong?" name="title" required maxLength={120} placeholder="AC not cooling"
               value={title} onChange={e => setTitle(e.target.value)} error={fieldErrors.title} />
        <div className="field">
          <label htmlFor="description">Details</label>
          <textarea id="description" required maxLength={2000} rows={4}
                    placeholder="Where is it, when did it start, anything you've tried"
                    value={description} onChange={e => setDescription(e.target.value)} />
          {fieldErrors.description && <span className="field-error">{fieldErrors.description}</span>}
        </div>
        <div className="field">
          <label htmlFor="priority">How urgent?</label>
          <select id="priority" value={priority} onChange={e => setPriority(e.target.value as MaintenancePriority)}>
            {PRIORITIES.map(p => <option key={p} value={p}>{p.toLowerCase()}</option>)}
          </select>
        </div>
        <p className="muted small">You can add photos on the next screen.</p>
        {create.error && !Object.keys(fieldErrors).length && <p className="error">{create.error.message}</p>}
        <div className="actions">
          <button type="submit" disabled={create.isPending || !chosenLease}>
            {create.isPending ? 'Sending…' : 'Send request'}
          </button>
        </div>
      </form>
    </section>
  );
}
