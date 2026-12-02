import type { InputHTMLAttributes } from 'react';

interface FieldProps extends InputHTMLAttributes<HTMLInputElement> {
  label: string;
  /** Message from the API's field errors, shown under the input. */
  error?: string;
}

export function Field({ label, error, id, ...input }: FieldProps) {
  const inputId = id ?? input.name;
  return (
    <div className="field">
      <label htmlFor={inputId}>{label}</label>
      <input id={inputId} aria-invalid={error ? true : undefined} {...input} />
      {error && <span className="field-error">{error}</span>}
    </div>
  );
}
