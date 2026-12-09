import { useEffect, useMemo, useRef, useState } from 'react';
import { BellRing, Mail, ShieldCheck, X } from 'lucide-react';
import { useAuth } from '../context/AuthContext';
import { useResources } from '../context/ResourceContext';
import { useToast } from '../context/ToastContext';
import Avatar from '../components/Avatar';
import AvatarCropModal from '../components/AvatarCropModal';
import Modal from '../components/Modal';
import { emitDataUpdate } from '../hooks/useAutoRefresh';
import {
  changeLoginCode,
  clearAllGroupAccessTokens,
  clearAvatarBlobCache,
  deleteUserAvatar,
  getVapidPublicKey,
  resolveResourceUrl,
  sendTestEmail,
  sendTestPush,
  subscribeWebPush,
  unsubscribeWebPush,
  updateMyProfile,
  uploadUserAvatar,
} from '../services/api';
import '../styles/ProfilePage.css';

function formatDate(value) {
  if (!value) return '—';
  return new Date(value).toLocaleDateString('en-GB', { day: '2-digit', month: 'short', year: 'numeric' });
}

function urlBase64ToUint8Array(base64String) {
  const padding = '='.repeat((4 - (base64String.length % 4)) % 4);
  const base64 = (base64String + padding).replace(/-/g, '+').replace(/_/g, '/');
  const raw = atob(base64);
  const out = new Uint8Array(raw.length);
  for (let i = 0; i < raw.length; i++) {
    out[i] = raw.charCodeAt(i);
  }
  return out;
}

export default function ProfilePage() {
  const { user, updateUser } = useAuth();
  const { myUploads, deleteResource } = useResources();
  const toast = useToast();
  const imageInput = useRef(null);
  const [editing, setEditing] = useState(false);
  const [name, setName] = useState(user?.name || '');
  const [mobile, setMobile] = useState(user?.mobile || '');
  const [savingProfile, setSavingProfile] = useState(false);
  const [imageError, setImageError] = useState('');
  const [cropSrc, setCropSrc] = useState('');
  const [search, setSearch] = useState('');

  const [secForm, setSecForm] = useState({ currentCode: '', password: '', newCode: '', confirmNewCode: '' });
  const [secSaving, setSecSaving] = useState(false);
  const [secError, setSecError] = useState('');
  const [secSuccess, setSecSuccess] = useState('');

  const [pushSupported, setPushSupported] = useState(false);
  const [pushConfigured, setPushConfigured] = useState(true);
  const [pushEnabled, setPushEnabled] = useState(false);
  const [pushBusy, setPushBusy] = useState(false);
  const [testEmailBusy, setTestEmailBusy] = useState(false);

  const displayName = user?.name?.trim() || 'D-Office User';
  const instituteName =
    user?.campus ||
    user?.institute ||
    user?.college ||
    user?.collegeName ||
    '';

  useEffect(() => {
    let active = true;
    async function initPushState() {
      const supported =
        typeof window !== 'undefined' &&
        'serviceWorker' in navigator &&
        'PushManager' in window &&
        'Notification' in window;
      if (active) setPushSupported(supported);
      if (!supported) return;

      try {
        const keyInfo = await getVapidPublicKey();
        if (active) setPushConfigured(Boolean(keyInfo?.configured && keyInfo?.publicKey));
        const reg = await navigator.serviceWorker.ready;
        const sub = await reg.pushManager.getSubscription();
        if (active) setPushEnabled(Boolean(sub));
      } catch {
        // Ignore transient checks
      }
    }
    initPushState();
    return () => { active = false; };
  }, []);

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
    setImageError('');
    setEditing(true);
  }

  function choosePhoto(event) {
    const file = event.target.files?.[0];
    event.target.value = '';
    if (!file) return;
    const allowedTypes = ['image/png', 'image/jpeg', 'image/webp'];
    if (!allowedTypes.includes(file.type)) {
      setImageError('Choose a PNG, JPG, or WEBP image.');
      return;
    }
    if (file.size > 5 * 1024 * 1024) {
      setImageError('Please choose an image smaller than 5 MB.');
      return;
    }
    const reader = new FileReader();
    reader.onload = () => {
      setImageError('');
      setCropSrc(String(reader.result));
    };
    reader.readAsDataURL(file);
  }

  async function handleSaveCroppedPhoto(croppedFile, smallFile) {
    try {
      const res = await uploadUserAvatar(croppedFile, smallFile);
      clearAvatarBlobCache();
      updateUser({
        profileImage: res.avatarUrl || '',
        profileImageLarge: res.avatarLargeUrl || res.avatarUrl || '',
      });
      emitDataUpdate(['groups', 'chat', 'resources', 'notifications', 'me']);
      setCropSrc('');
      toast.success('Profile photo updated.');
    } catch (err) {
      setCropSrc('');
      const msg = err?.message || 'Unable to upload profile photo.';
      setImageError(msg);
      toast.error(msg);
    }
  }

  async function handleRemovePhoto() {
    try {
      setImageError('');
      await deleteUserAvatar();
      clearAvatarBlobCache();
      updateUser({ profileImage: '', profileImageLarge: '' });
      emitDataUpdate(['groups', 'chat', 'resources', 'notifications', 'me']);
      toast.success('Profile photo removed.');
    } catch (err) {
      setImageError(err.message || 'Unable to remove profile photo.');
    }
  }

  async function saveProfile(event) {
    event.preventDefault();
    if (!name.trim()) return;
    if (mobile && !/^[0-9+()\-\s]{7,16}$/.test(mobile.trim())) {
      setImageError('Enter a valid mobile number.');
      return;
    }
    setSavingProfile(true);
    try {
      const updated = await updateMyProfile({ name: name.trim(), mobile: mobile.trim() });
      updateUser({
        name: updated?.name || name.trim(),
        mobile: updated?.mobile ?? mobile.trim(),
      });
      setEditing(false);
      toast.success('Profile saved.');
    } catch (err) {
      setImageError(err.message || 'Could not update profile.');
    } finally {
      setSavingProfile(false);
    }
  }

  async function handleTogglePush() {
    if (!pushSupported) {
      toast.error('Web Push is not supported in this browser.');
      return;
    }
    setPushBusy(true);
    try {
      const reg = await navigator.serviceWorker.ready;
      const existing = await reg.pushManager.getSubscription();
      if (existing) {
        await unsubscribeWebPush(existing.endpoint);
        await existing.unsubscribe();
        setPushEnabled(false);
        toast.success('Phone & browser push notifications disabled.');
      } else {
        const perm = await Notification.requestPermission();
        if (perm !== 'granted') {
          toast.error('Please allow notifications in your browser settings.');
          return;
        }
        const keyInfo = await getVapidPublicKey();
        if (!keyInfo?.configured || !keyInfo?.publicKey) {
          setPushConfigured(false);
          toast.error('Web Push VAPID keys are not configured on the backend yet.');
          return;
        }
        const subscription = await reg.pushManager.subscribe({
          userVisibleOnly: true,
          applicationServerKey: urlBase64ToUint8Array(keyInfo.publicKey),
        });
        await subscribeWebPush(subscription.toJSON());
        setPushEnabled(true);
        toast.success('Notifications enabled! You will now receive reminders and updates even when closed.');
      }
    } catch (err) {
      toast.error(err?.message || 'Unable to update notification settings.');
    } finally {
      setPushBusy(false);
    }
  }

  async function handleSendTestPush() {
    setPushBusy(true);
    try {
      const res = await sendTestPush();
      if ((res?.sentCount || 0) > 0) {
        toast.success(`Test push sent to ${res.sentCount} subscription(s).`);
      } else {
        toast.error('No active push subscriptions found for this device.');
      }
    } catch (err) {
      toast.error(err?.message || 'Test push failed.');
    } finally {
      setPushBusy(false);
    }
  }

  async function handleSendTestEmail() {
    setTestEmailBusy(true);
    try {
      const res = await sendTestEmail();
      if (res?.sent) {
        toast.success(`Test email sent via ${res.provider}!`);
      } else {
        toast.error(res?.message || 'Test email could not be sent.');
      }
    } catch (err) {
      toast.error(err?.message || 'Unable to send test email.');
    } finally {
      setTestEmailBusy(false);
    }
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
      clearAllGroupAccessTokens();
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
        <p>View and manage your profile photo, alerts, security, and uploaded resources.</p>
      </header>

      <section className="profile-summary-card">
        <div className="profile-summary-avatar-wrap">
          <Avatar src={user?.profileImageLarge || user?.profileImage} name={displayName} size="lg" />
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

      <Modal
        open={editing}
        onClose={() => {
          if (!savingProfile) setEditing(false);
        }}
        busy={savingProfile}
        className="profile-edit-modal"
        ariaLabel="Edit Profile"
      >
        <form onSubmit={saveProfile} style={{ display: 'flex', flexDirection: 'column', gap: 0 }}>
          <div className="profile-edit-modal-heading">
            <h2>Edit Profile</h2>
            <button
              type="button"
              className="dc-icon-close"
              onClick={() => setEditing(false)}
              disabled={savingProfile}
              aria-label="Close"
            >
              <X size={18} strokeWidth={2.2} />
            </button>
          </div>
          <div className="profile-photo-editor">
            <Avatar src={user?.profileImageLarge || user?.profileImage} name={displayName} size={64} />
            <div>
              <button type="button" className="profile-secondary-button" onClick={() => imageInput.current?.click()}>
                Change photo
              </button>
              {user?.profileImage && (
                <button type="button" className="profile-text-button" onClick={handleRemovePhoto}>
                  Remove photo
                </button>
              )}
              <small>JPG, PNG or WEBP · Max 5 MB · Crop, zoom &amp; rotate</small>
              <input
                ref={imageInput}
                type="file"
                accept=".png,.jpg,.jpeg,.webp,image/png,image/jpeg,image/webp"
                hidden
                onChange={choosePhoto}
              />
            </div>
          </div>
          <label className="profile-edit-field">Full name<input value={name} onChange={(event) => setName(event.target.value)} required maxLength={80} /></label>
          <label className="profile-edit-field">Mobile number<input type="tel" value={mobile} onChange={(event) => setMobile(event.target.value)} placeholder="Enter mobile number" maxLength={16} /></label>
          <label className="profile-edit-field">College email<input value={user?.email || ''} readOnly /></label>
          <label className="profile-edit-field">Institute / college<input value={instituteName || 'Not provided'} readOnly /></label>
          {imageError && <p className="profile-edit-error">{imageError}</p>}
          <div className="profile-edit-actions">
            <button type="button" className="profile-secondary-button" onClick={() => setEditing(false)} disabled={savingProfile}>Cancel</button>
            <button type="submit" className="profile-save-button" disabled={savingProfile}>
              {savingProfile ? 'Saving...' : 'Save changes'}
            </button>
          </div>
        </form>
      </Modal>

      {cropSrc && (
        <AvatarCropModal
          imageSrc={cropSrc}
          onCancel={() => setCropSrc('')}
          onSave={handleSaveCroppedPhoto}
        />
      )}

      <section className="profile-security-card" aria-labelledby="profile-push-title">
        <div className="profile-security-header">
          <div className="profile-security-icon" aria-hidden="true">
            <BellRing size={20} />
          </div>
          <div>
            <h2 id="profile-push-title">Phone &amp; Push Notifications</h2>
            <p>
              Receive alerts when a reminder is due, a task is assigned, or you are added to a group — even when the app is closed.
            </p>
          </div>
        </div>

        <p style={{ margin: '0 0 14px', fontSize: 13, color: 'var(--text-muted)', lineHeight: 1.5 }}>
          On iPhone / iPad Safari, install D-Office to your Home Screen first (Share → Add to Home Screen), then enable notifications here.
        </p>

        <div className="profile-security-actions" style={{ marginTop: 0 }}>
          <button
            type="button"
            className={pushEnabled ? 'profile-secondary-button' : 'profile-save-button'}
            onClick={handleTogglePush}
            disabled={pushBusy || !pushSupported}
          >
            {pushBusy
              ? 'Updating...'
              : pushEnabled
                ? 'Disable notifications'
                : 'Enable notifications'}
          </button>

          {pushEnabled && (
            <button
              type="button"
              className="profile-secondary-button"
              onClick={handleSendTestPush}
              disabled={pushBusy}
            >
              Send test push
            </button>
          )}

          {import.meta.env.DEV && (
            <button
              type="button"
              className="profile-secondary-button"
              onClick={handleSendTestEmail}
              disabled={testEmailBusy}
              style={{ display: 'inline-flex', alignItems: 'center', gap: 6 }}
            >
              <Mail size={15} />
              <span>{testEmailBusy ? 'Sending...' : 'Send test email'}</span>
            </button>
          )}
        </div>

        {!pushConfigured && (
          <p className="profile-edit-error" style={{ marginTop: 10 }}>
            Web Push VAPID keys are not set on the backend yet.
          </p>
        )}
      </section>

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
