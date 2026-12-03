import { useRef, useState, type ChangeEvent } from 'react';
import { Link, useParams } from 'react-router-dom';
import type { MaintenanceStatus } from '../api/types';
import { useAuth } from '../auth/AuthContext';
import { StatusBadge } from '../components/StatusBadge';
import { MAX_PHOTO_BYTES, PHOTO_TYPES, useChangeStatus, useMaintenance, useUploadPhoto } from './api';

const MAX_PHOTOS = 5;

export function MaintenanceDetailPage() {
  const requestId = Number(useParams().requestId);
  const { user } = useAuth();
  const isManager = user?.role === 'MANAGER';
  const detail = useMaintenance(requestId);
  const changeStatus = useChangeStatus(requestId);
  const upload = useUploadPhoto(requestId);
  const fileInput = useRef<HTMLInputElement>(null);
  const [note, setNote] = useState('');
  const [resolving, setResolving] = useState(false);
  const [fileError, setFileError] = useState<string | null>(null);

  if (detail.isPending) return <p className="muted">Loading…</p>;
  if (detail.error) return <p className="error">{detail.error.message}</p>;

  const { request, photos } = detail.data;
  const active = request.status === 'OPEN' || request.status === 'IN_PROGRESS';

  function move(status: MaintenanceStatus, withNote?: string) {
    changeStatus.mutate({ status, note: withNote || undefined }, { onSuccess: () => setResolving(false) });
  }

  function pickFile(event: ChangeEvent<HTMLInputElement>) {
    const file = event.target.files?.[0];
    event.target.value = ''; // so choosing the same file again still fires a change
    setFileError(null);
    if (!file) return;
    // The same rules the server enforces, checked first so the user isn't kept waiting for a refusal.
    if (!PHOTO_TYPES.includes(file.type)) return setFileError('Photos must be JPEG, PNG or WebP.');
    if (file.size > MAX_PHOTO_BYTES) return setFileError('Photos must be 5 MB or smaller.');
    upload.mutate(file);
  }

  return (
    <section>
      <p><Link to="/maintenance">← Maintenance</Link></p>
      <div className="page-head">
        <div>
          <h1>{request.title}</h1>
          <p className="muted">
            Unit {request.unitNumber}, {request.propertyName}
            {isManager && ` · ${request.tenantName}`} · reported {new Date(request.createdAt).toLocaleDateString('en-GB')}
          </p>
        </div>
        <div className="badges">
          <StatusBadge status={request.priority} />
          <StatusBadge status={request.status} />
        </div>
      </div>

      <div className="card">
        <p className="prewrap">{request.description}</p>
        {request.resolutionNote && (
          <p className="note"><strong>Note from the manager:</strong> {request.resolutionNote}</p>
        )}
      </div>

      {isManager && active && !resolving && (
        <div className="actions">
          {request.status === 'OPEN' && (
            <button onClick={() => move('IN_PROGRESS')} disabled={changeStatus.isPending}>Start work</button>
          )}
          <button className="secondary" onClick={() => setResolving(true)}>Mark resolved</button>
        </div>
      )}
      {isManager && resolving && (
        <div className="card stack">
          <div className="field">
            <label htmlFor="note">What was done? (the tenant sees this)</label>
            <textarea id="note" rows={3} maxLength={1000} value={note} onChange={e => setNote(e.target.value)} autoFocus />
          </div>
          <div className="actions">
            <button onClick={() => move('RESOLVED', note)} disabled={changeStatus.isPending}>Resolve</button>
            <button className="secondary" onClick={() => setResolving(false)}>Cancel</button>
          </div>
        </div>
      )}
      {!isManager && request.status === 'OPEN' && (
        <div className="actions">
          <button className="danger" disabled={changeStatus.isPending}
                  onClick={() => confirm('Cancel this request?') && move('CANCELLED')}>
            Cancel request
          </button>
        </div>
      )}
      {changeStatus.error && <p className="error">{changeStatus.error.message}</p>}

      <h2>Photos</h2>
      {photos.length === 0 && <p className="muted">No photos.</p>}
      <div className="photos">
        {photos.map(p => (
          // Signed links expire after 10 minutes; reloading the page fetches fresh ones.
          <a key={p.id} href={p.viewUrl} target="_blank" rel="noreferrer">
            <img src={p.viewUrl} alt={`Photo ${p.id} of the problem`} />
          </a>
        ))}
      </div>
      {active && photos.length < MAX_PHOTOS && (
        <div className="upload">
          <input ref={fileInput} type="file" accept={PHOTO_TYPES.join(',')} hidden onChange={pickFile} />
          <button className="secondary" onClick={() => fileInput.current?.click()} disabled={upload.isPending}>
            {upload.isPending ? 'Uploading…' : 'Add a photo'}
          </button>
          <span className="muted small">JPEG, PNG or WebP, up to 5 MB. {MAX_PHOTOS - photos.length} more allowed.</span>
        </div>
      )}
      {(fileError || upload.error) && <p className="error">{fileError ?? upload.error?.message}</p>}
    </section>
  );
}
