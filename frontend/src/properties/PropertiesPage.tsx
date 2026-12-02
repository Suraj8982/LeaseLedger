import { useState, type FormEvent } from 'react';
import { Link } from 'react-router-dom';
import { ApiError } from '../api/client';
import { Field } from '../components/Field';
import { useCreateProperty, useProperties, type PropertyInput } from './api';

const EMPTY: PropertyInput = { name: '', address: '', city: 'Dubai' };

export function PropertiesPage() {
  const properties = useProperties();
  const create = useCreateProperty();
  const [form, setForm] = useState(EMPTY);
  const [showForm, setShowForm] = useState(false);

  const fieldErrors = create.error instanceof ApiError ? create.error.fieldErrors : {};
  const set = (key: keyof PropertyInput) => (e: { target: { value: string } }) =>
    setForm({ ...form, [key]: e.target.value });

  function submit(event: FormEvent) {
    event.preventDefault();
    create.mutate(form, {
      onSuccess: () => {
        setForm(EMPTY);
        setShowForm(false);
      },
    });
  }

  return (
    <section>
      <div className="page-head">
        <h1>Properties</h1>
        {!showForm && <button onClick={() => setShowForm(true)}>Add property</button>}
      </div>

      {showForm && (
        <form className="card form-grid" onSubmit={submit}>
          <Field label="Name" name="name" required value={form.name} onChange={set('name')} error={fieldErrors.name} />
          <Field label="Address" name="address" required value={form.address} onChange={set('address')}
                 error={fieldErrors.address} />
          <Field label="City" name="city" required value={form.city} onChange={set('city')} error={fieldErrors.city} />
          {create.error && <p className="error span">{create.error.message}</p>}
          <div className="actions span">
            <button type="submit" disabled={create.isPending}>{create.isPending ? 'Saving…' : 'Save'}</button>
            <button type="button" className="secondary" onClick={() => setShowForm(false)}>Cancel</button>
          </div>
        </form>
      )}

      {properties.isPending && <p className="muted">Loading…</p>}
      {properties.error && <p className="error">{properties.error.message}</p>}
      {properties.data && properties.data.items.length === 0 && (
        <p className="empty">No properties yet. Add your first building to start adding units.</p>
      )}
      {properties.data && properties.data.items.length > 0 && (
        <table>
          <thead>
            <tr>
              <th>Name</th>
              <th>City</th>
              <th className="num">Units</th>
              <th className="num">Vacant</th>
            </tr>
          </thead>
          <tbody>
            {properties.data.items.map(p => (
              <tr key={p.id}>
                <td><Link to={`/properties/${p.id}`}>{p.name}</Link></td>
                <td>{p.city}</td>
                <td className="num">{p.unitCount}</td>
                <td className="num">{p.vacantUnitCount}</td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </section>
  );
}
