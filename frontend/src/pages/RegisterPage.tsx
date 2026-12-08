import { useState, type FormEvent } from 'react';
import { Link, Navigate } from 'react-router-dom';
import { ApiError } from '../api/client';
import type { Role } from '../api/types';
import { useAuth } from '../auth/AuthContext';
import { Field } from '../components/Field';

export function RegisterPage() {
  const { user, register } = useAuth();
  const [form, setForm] = useState({ fullName: '', email: '', password: '', role: 'MANAGER' as Role });
  const [error, setError] = useState<string | null>(null);
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});
  const [busy, setBusy] = useState(false);

  if (user) return <Navigate to="/home" replace />;

  const set = (key: keyof typeof form) => (e: { target: { value: string } }) =>
    setForm({ ...form, [key]: e.target.value });

  async function submit(event: FormEvent) {
    event.preventDefault();
    setBusy(true);
    setError(null);
    setFieldErrors({});
    try {
      await register(form);
    } catch (e) {
      if (e instanceof ApiError) {
        setError(e.message);
        setFieldErrors(e.fieldErrors);
      } else {
        setError('Something went wrong');
      }
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="auth-card">
      <h1>Create an account</h1>
      <form onSubmit={submit}>
        <fieldset className="role-choice">
          <legend>I am a</legend>
          {(['MANAGER', 'TENANT'] as Role[]).map(role => (
            <label key={role}>
              <input type="radio" name="role" value={role} checked={form.role === role} onChange={set('role')} />
              {role === 'MANAGER' ? 'Property manager' : 'Tenant'}
            </label>
          ))}
        </fieldset>
        <Field label="Full name" name="fullName" autoComplete="name" required
               value={form.fullName} onChange={set('fullName')} error={fieldErrors.fullName} />
        <Field label="Email" name="email" type="email" autoComplete="email" required
               value={form.email} onChange={set('email')} error={fieldErrors.email} />
        <Field label="Password (8 or more characters)" name="password" type="password"
               autoComplete="new-password" required minLength={8}
               value={form.password} onChange={set('password')} error={fieldErrors.password} />
        {error && <p className="error">{error}</p>}
        <button type="submit" disabled={busy}>{busy ? 'Creating…' : 'Create account'}</button>
      </form>
      <p className="muted">
        Already registered? <Link to="/login">Log in</Link>
      </p>
    </div>
  );
}
