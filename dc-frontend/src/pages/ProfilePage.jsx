import { useMemo, useRef, useState } from 'react';
import { ShieldCheck, X } from 'lucide-react';
import { useAuth } from '../context/AuthContext';
import { useResources } from '../context/ResourceContext';
import { useToast } from '../context/ToastContext';
import { changeLoginCode, resolveResourceUrl } from '../services/api';
import '../styles/ProfilePage.css';

function formatDate(value) {
  if (!value) return '—';
  return new Date(value).toLocaleDateString('en-GB', { day: '2-digit', month: 'short', year: 'numeric' });
}

export default function ProfilePage() {
  const { user, updateUser } = useAuth();
  const { myUploads, deleteResource } = useResources();
  const toast = useToast();
  const imageInput = useRef(null);
  const [editing, setEditing] = useState(false);
  const [name, setName] = useState(user?.name || '');
  const [mobile, setMobile] = useState(user?.mobile || '');
  const [profileImage, setProfileImage] = useState(user?.profileImage || '');
  const [imageError, setImageError] = useState('');
  const [search, setSearch] = useState('');
  const [secForm, setSecForm] = useState({ currentCode: '', password: '', newCode: '', confirmNewCode: '' });
  const [secSaving, setSecSaving] = useState(false);
  const [secError, setSecError] = useState('');
  const [secSuccess, setSecSuccess] = useState('');

  const displayName = user?.name?.trim() || 'D-Office User';
  const instituteName =
    user?.campus ||
    user?.institute ||
    user?.college ||
    user?.collegeName ||
    '';
  const initials = displayName.split(/\s+/).filter(Boolean).slice(0, 2).map((part) => part[0].toUpperCase()).join('') || 'U';

  const visibleUploads = useMemo(() => myUploads.filter((item) => {
    const query = search.trim().toLowerCase();
    if (!query) return true;
    return [item.title, item.originalFilename]
      .filter(Boolean)
      .join(' ')
      .toLowerCase()
      .includes(query);
  }), [myUploads, search]);

  function startEditing() {
    setName(user?.name || '');
    setMobile(user?.mobile || '');
    setProfileImage(user?.profileImage || '');
    setImageError('');
    setEditing(true);
  }

  function choosePhoto(event) {
    const file = event.target.files?.[0];
    if (!file) return;
    if (!file.type.startsWith('image/')) {
      setImageError('Choose an image file.');
      return;
    }
    if (file.size > 2 * 1024 * 1024) {
      setImageError('Please choose an image smaller than 2 MB.');
      return;
    }
    const reader = new FileReader();
    reader.onload = () => { setProfileImage(String(reader.result)); setImageError(''); };
    reader.readAsDataURL(file);
  }

  function saveProfile(event) {
    event.preventDefault();
    if (!name.trim()) return;
    if (mobile && !/^[0-9+()\-\s]{7,16}$/.test(mobile.trim())) {
      setImageError('Enter a valid mobile number.');
      return;
    }
    updateUser({ name: name.trim(), mobile: mobile.trim(), profileImage });
    setEditing(false);
  }

  async function openResource(item, action = 'preview') {
    try {
      const target = await resolveResourceUrl(item.id, action);
      if (action === 'download') {
        const link = document.createElement('a');
        link.href = target.url;
        link.download = item.originalFilename || 'resource';
        document.body.appendChild(link);
        link.click();
        link.remove();
      } else {
        window.open(target.url, '_blank', 'noopener,noreferrer');
      }
      if (target.revoke) setTimeout(target.revoke, 60000);
    } catch (error) {
      toast.error(error.message || 'Unable to open resource.');
    }
  }

  async function handleDelete(item) {
    if (!window.confirm(`Delete "${item.title}"?\n\nThe file will be removed from the library for everyone.`)) return;

    try {
      await deleteResource(item.id);
      toast.success('Upload deleted.');
    } catch (error) {
      toast.error(error.message || 'Unable to delete this upload.');
    }
  }

  async function handleSecuritySubmit(event) {
    event.preventDefault();
    setSecError('');
    setSecSuccess('');
    if (!/^[0-9]{4,8}$/.test(secForm.newCode)) {
      setSecError('New login code must be 4 to 8 digits.');
      return;
    }
    if (secForm.newCode !== secForm.confirmNewCode) {
      setSecError('New login codes do not match.');
      return;
    }
    setSecSaving(true);
    try {
      const res = await changeLoginCode(secForm);
      setSecForm({ currentCode: '', password: '', newCode: '', confirmNewCode: '' });
      const msg = res?.message || 'Login code updated successfully.';
      setSecSuccess(msg);
      toast.success(msg);
    } catch (error) {
      setSecError(error.message || 'Unable to update login code.');
    } finally {
      setSecSaving(false);
    }
  }

  return (
    <main className="profile-page">
      <header className="profile-heading">
        <h1>My Profile</h1>
        <p>View and manage your profile information and your uploaded resources.</p>
      </header>

      <section className="profile-summary-card">
        <div className="profile-summary-avatar-wrap">
          {user?.profileImage ? (
            <img className="profile-summary-avatar" src={user.profileImage} alt={`${displayName} profile`} />
          ) : (
            <div className="profile-summary-avatar profile-summary-initials">{initials}</div>
          )}
        </div>
        <div className="profile-summary-divider" />
        <div className="profile-summary-info">
          <h2>{displayName}</h2>
          <div className="profile-summary-meta">
            <span><span aria-hidden="true">✉</span>{user?.email || 'Email not provided'}</span>
            <span><span aria-hidden="true">▦</span>{instituteName || 'Institute not provided'}</span>
          </div>
          {user?.mobile && <p className="profile-summary-mobile">Mobile: {user.mobile}</p>}
        </div>
        <button className="profile-edit-button" type="button" onClick={startEditing}>✎ <span>Edit Profile</span></button>
      </section>

      {editing && (
        <div className="profile-modal-backdrop" role="presentation" onMouseDown={(event) => { if (event.target === event.currentTarget) setEditing(false); }}>
          <form className="profile-edit-modal" onSubmit={saveProfile}>
            <div className="profile-edit-modal-heading"><h2>Edit Profile</h2><button type="button" className="dc-icon-close" onClick={() => setEditing(false)} aria-label="Close"><X size={18} strokeWidth={2.2} /></button></div>
            <div className="profile-photo-editor">
              {profileImage ? <img src={profileImage} alt="Profile preview" /> : <div className="profile-photo-placeholder">{initials}</div>}
              <div><button type="button" className="profile-secondary-button" onClick={() => imageInput.current?.click()}>Change photo</button>
                {profileImage && <button type="button" className="profile-text-button" onClick={() => setProfileImage('')}>Remove photo</button>}
                <small>JPG, PNG or WEBP · Max 2 MB</small>
                <input ref={imageInput} type="file" accept="image/*" hidden onChange={choosePhoto} />
              </div>
            </div>
            <label className="profile-edit-field">Full name<input value={name} onChange={(event) => setName(event.target.value)} required maxLength={80} /></label>
            <label className="profile-edit-field">Mobile number<input type="tel" value={mobile} onChange={(event) => setMobile(event.target.value)} placeholder="Enter mobile number" maxLength={16} /></label>
            <label className="profile-edit-field">College email<input value={user?.email || ''} readOnly /></label>
            <label className="profile-edit-field">Institute / college<input value={instituteName || 'Not provided'} readOnly /></label>
            {imageError && <p className="profile-edit-error">{imageError}</p>}
            <div className="profile-edit-actions"><button type="button" className="profile-secondary-button" onClick={() => setEditing(false)}>Cancel</button><button type="submit" className="profile-save-button">Save changes</button></div>
          </form>
        </div>
      )}

      <section className="profile-security-card" aria-labelledby="profile-security-title">
        <div className="profile-security-header">
          <div className="profile-security-icon" aria-hidden="true">
            <ShieldCheck size={20} />
          </div>
          <div>
            <h2 id="profile-security-title">Security · App Lock Code</h2>
            <p>Change your 4 to 8 digit code required when opening D-Office.</p>
          </div>
        </div>

        <form onSubmit={handleSecuritySubmit}>
          <div className="profile-security-grid">
            <label className="profile-security-field">
              Current login code
              <input
                type="password"
                inputMode="numeric"
                pattern="[0-9]*"
                maxLength={8}
                placeholder="Current code"
                value={secForm.currentCode}
                onChange={(e) => setSecForm({ ...secForm, currentCode: e.target.value.replace(/\D/g, '').slice(0, 8) })}
                required
              />
            </label>

            <label className="profile-security-field">
              Account password
              <input
                type="password"
                autoComplete="current-password"
                placeholder="Your account password"
                value={secForm.password}
                onChange={(e) => setSecForm({ ...secForm, password: e.target.value })}
                required
              />
            </label>

            <label className="profile-security-field">
              New login code (4–8 digits)
              <input
                type="password"
                inputMode="numeric"
                pattern="[0-9]*"
                minLength={4}
                maxLength={8}
                placeholder="New numeric code"
                value={secForm.newCode}
                onChange={(e) => setSecForm({ ...secForm, newCode: e.target.value.replace(/\D/g, '').slice(0, 8) })}
                required
              />
            </label>

            <label className="profile-security-field">
              Confirm new login code
              <input
                type="password"
                inputMode="numeric"
                pattern="[0-9]*"
                minLength={4}
                maxLength={8}
                placeholder="Re-enter new code"
                value={secForm.confirmNewCode}
                onChange={(e) => setSecForm({ ...secForm, confirmNewCode: e.target.value.replace(/\D/g, '').slice(0, 8) })}
                required
              />
            </label>
          </div>

          <div className="profile-security-actions">
            <button type="submit" className="profile-save-button" disabled={secSaving}>
              {secSaving ? 'Updating...' : 'Update login code'}
            </button>
            {secError && <span className="profile-edit-error" role="alert">{secError}</span>}
            {secSuccess && <span style={{ color: 'var(--success)', fontSize: '13.5px', fontWeight: 600 }} role="status">{secSuccess}</span>}
          </div>
        </form>
      </section>

      <section className="my-uploads-card">
        <div className="my-uploads-heading">
          <div className="my-uploads-icon" aria-hidden="true">⇧</div>
          <div><h2>My Uploads</h2><p>Resources you have uploaded to the library.</p></div>
          <span className="my-uploads-count">{myUploads.length} uploads</span>
        </div>
        <div className="my-uploads-toolbar">
          <input type="search" value={search} onChange={(event) => setSearch(event.target.value)} placeholder="Search your uploads..." aria-label="Search your uploads" />
        </div>
        {visibleUploads.length ? (
          <div className="my-uploads-table-wrap"><table className="my-uploads-table"><thead><tr><th>#</th><th>Resource Name</th><th>File</th><th>Upload Date</th><th>Actions</th></tr></thead>
            <tbody>{visibleUploads.map((item, index) => <tr key={item.id}><td>{index + 1}</td><td><span className="my-upload-file-mark">{(item.originalFilename?.split('.').pop() || 'FILE').toUpperCase().slice(0, 3)}</span>{item.title}</td><td>{item.originalFilename || '—'}</td><td>{formatDate(item.uploadedAt)}</td><td className="my-upload-actions">
              <button
                className="my-upload-action"
                type="button"
                onClick={() => openResource(item, 'preview')}
                title="Preview"
                aria-label="Preview"
              >
                👁
              </button>

              <button
                className="my-upload-action"
                type="button"
                onClick={() => openResource(item, 'download')}
                title="Download"
                aria-label="Download"
              >
                ↓
              </button>

              <button
                className="my-upload-action delete"
                type="button"
                onClick={() => handleDelete(item)}
                title="Delete"
                aria-label="Delete"
              >
                🗑
              </button>
            </td></tr>)}</tbody>
          </table></div>
        ) : <div className="my-uploads-empty"><div>⇧</div><h3>{myUploads.length ? 'No matching uploads' : 'You have not uploaded anything yet'}</h3><p>{myUploads.length ? 'Try changing your search.' : 'Your uploaded resources will appear here.'}</p></div>}
        <div className="my-uploads-footer"><span>Showing {visibleUploads.length} of {myUploads.length} uploads</span></div>
      </section>
    </main>
  );
}
