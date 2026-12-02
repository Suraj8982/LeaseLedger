import { useState, type FormEvent } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { ApiError } from '../api/client';
import { Field } from '../components/Field';
import { formatAed } from '../format';
import { useAddUnit, useDeleteProperty, useDeleteUnit, useProperty, useUnits, type UnitInput } from './api';

const EMPTY_UNIT: UnitInput = { unitNumber: '', bedrooms: 1, monthlyRent: '' };

export function PropertyDetailPage() {
  const propertyId = Number(useParams().propertyId);
  const navigate = useNavigate();
  const property = useProperty(propertyId);
  const units = useUnits(propertyId);
  const addUnit = useAddUnit(propertyId);
  const deleteUnit = useDeleteUnit(propertyId);
  const deleteProperty = useDeleteProperty();
  const [form, setForm] = useState(EMPTY_UNIT);

  const fieldErrors = addUnit.error instanceof ApiError ? addUnit.error.fieldErrors : {};

  function submit(event: FormEvent) {
    event.preventDefault();
    addUnit.mutate(form, { onSuccess: () => setForm(EMPTY_UNIT) });
  }

  function removeProperty() {
    if (!confirm('Delete this property? This cannot be undone.')) return;
    deleteProperty.mutate(propertyId, { onSuccess: () => navigate('/properties') });
  }

  if (property.isPending) return <p className="muted">Loading…</p>;
  // Another manager's property returns 404 from the API, so it looks the same as a missing one.
  if (property.error) return <p className="error">{property.error.message}</p>;

  return (
    <section>
      <p><Link to="/properties">← Properties</Link></p>
      <div className="page-head">
        <div>
          <h1>{property.data.name}</h1>
          <p className="muted">{property.data.address}, {property.data.city}</p>
        </div>
        <button className="danger" onClick={removeProperty} disabled={deleteProperty.isPending}>
          Delete property
        </button>
      </div>
      {deleteProperty.error && <p className="error">{deleteProperty.error.message}</p>}

      <h2>Units</h2>
      {units.data && units.data.length === 0 && <p className="empty">No units yet.</p>}
      {units.data && units.data.length > 0 && (
        <table>
          <thead>
            <tr>
              <th>Unit</th>
              <th className="num">Bedrooms</th>
              <th className="num">Monthly rent</th>
              <th>Status</th>
              <th />
            </tr>
          </thead>
          <tbody>
            {units.data.map(u => (
              <tr key={u.id}>
                <td>{u.unitNumber}</td>
                <td className="num">{u.bedrooms}</td>
                <td className="num">{formatAed(u.monthlyRent)}</td>
                <td><span className={`status status-${u.status.toLowerCase()}`}>{u.status.toLowerCase()}</span></td>
                <td className="num">
                  {u.status !== 'OCCUPIED' && (
                    <button className="link danger" onClick={() => deleteUnit.mutate(u.id)}>Delete</button>
                  )}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
      {deleteUnit.error && <p className="error">{deleteUnit.error.message}</p>}

      <h3>Add a unit</h3>
      <form className="card form-grid" onSubmit={submit}>
        <Field label="Unit number" name="unitNumber" required value={form.unitNumber}
               onChange={e => setForm({ ...form, unitNumber: e.target.value })} error={fieldErrors.unitNumber} />
        <Field label="Bedrooms" name="bedrooms" type="number" min={0} max={20} required value={form.bedrooms}
               onChange={e => setForm({ ...form, bedrooms: Number(e.target.value) })} error={fieldErrors.bedrooms} />
        <Field label="Monthly rent (AED)" name="monthlyRent" inputMode="decimal" required placeholder="8500.00"
               value={form.monthlyRent} onChange={e => setForm({ ...form, monthlyRent: e.target.value })}
               error={fieldErrors.monthlyRent} />
        {addUnit.error && !Object.keys(fieldErrors).length && <p className="error span">{addUnit.error.message}</p>}
        <div className="actions span">
          <button type="submit" disabled={addUnit.isPending}>{addUnit.isPending ? 'Adding…' : 'Add unit'}</button>
        </div>
      </form>
    </section>
  );
}
