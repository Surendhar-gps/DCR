import { useCallback, useEffect, useState } from 'react';
import { getReminders, createReminder, deleteReminder } from '../services/api';
import { useToast } from '../context/ToastContext';
import ResourceSlashInput from '../components/ResourceSlashInput';
import TaggedResourcePills from '../components/TaggedResourcePills';
import { emitDataUpdate, useAutoRefresh } from '../hooks/useAutoRefresh';
import '../styles/NewModules.css';

function formatWhen(value) {
  if (!value) return '—';
  const s = String(value).trim();
  const hasOffset = /[zZ]$|[+-]\d{2}:?\d{2}$/.test(s);
  const d = new Date(hasOffset ? s : `${s}Z`);
  if (Number.isNaN(d.getTime())) return '—';
  return d.toLocaleString('en-IN', {
    day: '2-digit',
    month: 'short',
    year: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
  });
}

export default function RemindersPage() {
  const toast = useToast();
  const [reminders, setReminders] = useState([]);
  const [title, setTitle] = useState('');
  const [notes, setNotes] = useState('');
  const [remindAt, setRemindAt] = useState('');
  const [repeatCount, setRepeatCount] = useState(1);
  const [intervalValue, setIntervalValue] = useState(15);
  const [intervalUnit, setIntervalUnit] = useState('minutes');
  const [taggedResources, setTaggedResources] = useState([]);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');

  const load = useCallback(async ({ silent = false } = {}) => {
    try {
      if (!silent) {
        setLoading(true);
      }
      const data = await getReminders();
      setReminders(Array.isArray(data) ? data : []);
    } catch (err) {
      if (!silent) {
        setError(err.message || 'Unable to load reminders.');
      }
    } finally {
      if (!silent) {
        setLoading(false);
      }
    }
  }, []);

  useEffect(() => {
    load();
  }, [load]);

  useAutoRefresh(() => load({ silent: true }), {
    intervalMs: 8000,
    scopes: ['reminders', 'notifications'],
  });

  async function handleCreate(e) {
    e.preventDefault();
    if (!title.trim() || !remindAt) {
      setError('Please enter what to remind and when.');
      return;
    }

    const multiplier =
      intervalUnit === 'days' ? 1440 : intervalUnit === 'hours' ? 60 : 1;
    const intervalMinutes = Math.max(1, Number(intervalValue || 1) * multiplier);

    try {
      setSaving(true);
      setError('');
      await createReminder({
        title: title.trim(),
        notes: notes.trim(),
        remindAt,
        repeatCount: Math.max(1, Number(repeatCount || 1)),
        intervalMinutes,
        taggedResourceIds: taggedResources.map((r) => r.id),
      });
      setTitle('');
      setNotes('');
      setRemindAt('');
      setRepeatCount(1);
      setTaggedResources([]);
      await load({ silent: true });
      emitDataUpdate(['reminders', 'notifications']);
      toast.success('Reminder scheduled.');
    } catch (err) {
      const msg = err.message || 'Could not create reminder.';
      setError(msg);
      toast.error(msg);
    } finally {
      setSaving(false);
    }
  }

  async function handleDelete(id) {
    if (!window.confirm('Delete this reminder?')) return;
    try {
      await deleteReminder(id);
      setReminders((prev) => prev.filter((r) => r.id !== id));
      emitDataUpdate(['reminders']);
      toast.success('Reminder deleted.');
    } catch (err) {
      const msg = err.message || 'Could not delete reminder.';
      setError(msg);
      toast.error(msg);
    }
  }

  return (
    <main className="dc-page">
      <div className="dc-page-head">
        <div>
          <span className="dc-eyebrow">ALERTS & SCHEDULING</span>
          <h1>Reminders</h1>
          <p>Set scheduled reminders with repeat count — sends both in-app notifications and email reminders.</p>
        </div>
      </div>

      {error && <div className="dc-error" style={{ marginBottom: 14 }}>{error}</div>}

      <div className="reminders-grid">
        <form className="dc-card reminder-form-card" onSubmit={handleCreate}>
          <h3 style={{ margin: 0 }}>Create Reminder</h3>

          <label className="reminder-field">
            <span>Remind me about *</span>
            <input
              className="dc-input"
              placeholder="e.g. Submit Operating Systems assignment"
              value={title}
              onChange={(e) => setTitle(e.target.value)}
              required
            />
          </label>

          <label className="reminder-field">
            <span>Date & Time *</span>
            <input
              className="dc-input"
              type="datetime-local"
              value={remindAt}
              onChange={(e) => setRemindAt(e.target.value)}
              required
            />
          </label>

          <div className="reminder-row-2">
            <label className="reminder-field">
              <span>How many times *</span>
              <input
                className="dc-input"
                type="number"
                min={1}
                max={50}
                value={repeatCount}
                onChange={(e) => setRepeatCount(e.target.value)}
              />
            </label>

            <label className="reminder-field">
              <span>Repeat every</span>
              <div style={{ display: 'flex', gap: 6 }}>
                <input
                  className="dc-input"
                  type="number"
                  min={1}
                  value={intervalValue}
                  onChange={(e) => setIntervalValue(e.target.value)}
                  disabled={Number(repeatCount) <= 1}
                />
                <select
                  className="dc-select"
                  value={intervalUnit}
                  onChange={(e) => setIntervalUnit(e.target.value)}
                  disabled={Number(repeatCount) <= 1}
                >
                  <option value="minutes">Min</option>
                  <option value="hours">Hr</option>
                  <option value="days">Day</option>
                </select>
              </div>
            </label>
          </div>

          <div className="reminder-field">
            <span>Notes (optional, type / to tag a resource)</span>
            <ResourceSlashInput
              multiline
              value={notes}
              onChange={setNotes}
              taggedResources={taggedResources}
              onTagResource={(res) => setTaggedResources((prev) => [...prev, res])}
              onUntagResource={(id) =>
                setTaggedResources((prev) => prev.filter((r) => r.id !== id))
              }
              placeholder="Add details or type / to attach a resource..."
            />
          </div>

          <button type="submit" className="dc-btn-primary" disabled={saving}>
            {saving ? 'Scheduling...' : 'Set Reminder'}
          </button>
        </form>

        <section>
          <h3 style={{ margin: '0 0 12px' }}>Scheduled Reminders ({reminders.length})</h3>
          {loading ? (
            <p style={{ color: '#536675', fontSize: 14 }}>Loading reminders...</p>
          ) : reminders.length ? (
            reminders.map((r) => (
              <article className="dc-card reminder-item-card" key={r.id}>
                <div style={{ minWidth: 0, flex: 1 }}>
                  <div style={{ display: 'flex', gap: 8, alignItems: 'center', flexWrap: 'wrap' }}>
                    <span className={`dc-badge ${r.active ? 'mint' : 'low'}`}>
                      {r.active ? 'Active' : 'Completed'}
                    </span>
                    <span className="dc-badge">
                      Sent {r.sentCount} / {r.repeatCount}
                    </span>
                    <strong className={!r.active ? 'dc-strike' : ''} style={{ fontSize: 16 }}>
                      {r.title}
                    </strong>
                  </div>

                  {r.notes && (
                    <p style={{ margin: '8px 0 4px', fontSize: 13.5, color: '#314452' }}>
                      {r.notes}
                    </p>
                  )}

                  <TaggedResourcePills resources={r.taggedResources} />

                  <div style={{ marginTop: 8, fontSize: 12, color: '#536675' }}>
                    {r.active ? `Next reminder: ${formatWhen(r.nextTriggerAt)}` : `Started: ${formatWhen(r.remindAt)}`}
                    {r.repeatCount > 1 && ` · Repeats every ${r.intervalMinutes} min`}
                    {' · App + Email'}
                  </div>
                </div>

                <button
                  type="button"
                  className="dc-btn-danger"
                  onClick={() => handleDelete(r.id)}
                >
                  Delete
                </button>
              </article>
            ))
          ) : (
            <div className="dc-card" style={{ padding: 26, textAlign: 'center', color: '#536675' }}>
              No reminders scheduled yet. Create one on the left to receive in-app and email alerts.
            </div>
          )}
        </section>
      </div>
    </main>
  );
}
