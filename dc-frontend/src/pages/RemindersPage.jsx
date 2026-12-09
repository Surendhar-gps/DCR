import { useCallback, useEffect, useMemo, useState } from 'react';
import {
  Check,
  ChevronDown,
  ChevronUp,
  Clock,
  RefreshCw,
  RotateCcw,
  Trash2,
  XCircle,
} from 'lucide-react';
import {
  cancelReminder,
  createReminder,
  deleteReminder,
  getReminders,
  markReminderDone,
  resendReminderDelivery,
  snoozeReminder,
  undoReminderDone,
} from '../services/api';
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

function effectiveStatus(r) {
  if (r.status) return r.status;
  if (r.active) return 'ACTIVE';
  return r.sentCount >= r.repeatCount ? 'EXPIRED' : 'CANCELLED';
}

function statusMeta(status) {
  switch (status) {
    case 'ACTIVE':
      return { label: 'Active', badgeClass: 'mint' };
    case 'DONE':
      return { label: 'Done', badgeClass: 'done' };
    case 'CANCELLED':
      return { label: 'Cancelled', badgeClass: 'low' };
    case 'EXPIRED':
      return { label: 'Expired', badgeClass: 'amber' };
    default:
      return { label: status || 'Done', badgeClass: 'low' };
  }
}

function deliveryStatusClass(status) {
  switch ((status || '').toUpperCase()) {
    case 'SENT':
      return 'sent';
    case 'FAILED':
      return 'failed';
    case 'SKIPPED':
      return 'skipped';
    default:
      return 'pending';
  }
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
  const [busyId, setBusyId] = useState(null);
  const [openDeliveries, setOpenDeliveries] = useState({});
  const [error, setError] = useState('');

  const load = useCallback(async ({ silent = false } = {}) => {
    try {
      if (!silent) setLoading(true);
      const data = await getReminders();
      setReminders(Array.isArray(data) ? data : []);
    } catch (err) {
      if (!silent) {
        setError(err.message || 'Unable to load reminders.');
      }
    } finally {
      if (!silent) setLoading(false);
    }
  }, []);

  useEffect(() => {
    load();
  }, [load]);

  useAutoRefresh(() => load({ silent: true }), {
    intervalMs: 6000,
    scopes: ['reminders', 'notifications'],
  });

  const { activeList, completedList } = useMemo(() => {
    const active = [];
    const completed = [];
    for (const r of reminders) {
      if (effectiveStatus(r) === 'ACTIVE') {
        active.push(r);
      } else {
        completed.push(r);
      }
    }
    return { activeList: active, completedList: completed };
  }, [reminders]);

  function replaceReminder(updated) {
    setReminders((prev) => prev.map((item) => (item.id === updated.id ? updated : item)));
  }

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

  async function handleMarkDone(id) {
    try {
      setBusyId(id);
      const updated = await markReminderDone(id);
      replaceReminder(updated);
      emitDataUpdate(['reminders', 'notifications']);
      toast.success('Reminder marked done. Remaining repeats cancelled.');
    } catch (err) {
      toast.error(err.message || 'Could not mark reminder as done.');
    } finally {
      setBusyId(null);
    }
  }

  async function handleUndo(id) {
    try {
      setBusyId(id);
      const updated = await undoReminderDone(id);
      replaceReminder(updated);
      emitDataUpdate(['reminders', 'notifications']);
      toast.success(
        updated.active
          ? 'Reminder reactivated for remaining repeats.'
          : 'No future repeats left.'
      );
    } catch (err) {
      toast.error(err.message || 'Could not undo completion.');
    } finally {
      setBusyId(null);
    }
  }

  async function handleCancel(id) {
    try {
      setBusyId(id);
      const updated = await cancelReminder(id);
      replaceReminder(updated);
      emitDataUpdate(['reminders', 'notifications']);
      toast.success('Reminder series cancelled.');
    } catch (err) {
      toast.error(err.message || 'Could not cancel reminder.');
    } finally {
      setBusyId(null);
    }
  }

  async function handleSnooze(id, preset) {
    try {
      setBusyId(id);
      const updated = await snoozeReminder(id, { preset });
      replaceReminder(updated);
      emitDataUpdate(['reminders', 'notifications']);
      toast.success('Reminder snoozed.');
    } catch (err) {
      toast.error(err.message || 'Could not snooze reminder.');
    } finally {
      setBusyId(null);
    }
  }

  async function handleResend(reminderId, deliveryId) {
    try {
      setBusyId(reminderId);
      const updated = await resendReminderDelivery(reminderId, deliveryId);
      replaceReminder(updated);
      toast.success('Resend queued.');
      window.setTimeout(() => load({ silent: true }), 2500);
    } catch (err) {
      toast.error(err.message || 'Could not resend delivery.');
    } finally {
      setBusyId(null);
    }
  }

  async function handleDelete(id) {
    if (!window.confirm('Delete this reminder permanently?')) return;
    try {
      setBusyId(id);
      await deleteReminder(id);
      setReminders((prev) => prev.filter((r) => r.id !== id));
      emitDataUpdate(['reminders', 'notifications']);
      toast.success('Reminder deleted.');
    } catch (err) {
      const msg = err.message || 'Could not delete reminder.';
      setError(msg);
      toast.error(msg);
    } finally {
      setBusyId(null);
    }
  }

  function renderReminderCard(r) {
    const status = effectiveStatus(r);
    const meta = statusMeta(status);
    const deliveries = Array.isArray(r.deliveries) ? r.deliveries : [];
    const deliveriesOpen = Boolean(openDeliveries[r.id]);
    const isBusy = busyId === r.id;

    return (
      <article className="dc-card reminder-item-card" key={r.id}>
        <div className="reminder-card-main">
          <div className="reminder-card-header">
            <span className={`dc-badge ${meta.badgeClass}`}>{meta.label}</span>
            <span className="dc-badge">
              Sent {r.sentCount} / {r.repeatCount}
            </span>
            <strong
              className={status !== 'ACTIVE' ? 'dc-strike' : ''}
              style={{ fontSize: 16 }}
            >
              {r.title}
            </strong>
          </div>

          {r.notes && (
            <p className="reminder-card-notes">{r.notes}</p>
          )}

          <TaggedResourcePills resources={r.taggedResources} />

          <div className="reminder-card-meta">
            {status === 'ACTIVE'
              ? `Next reminder: ${formatWhen(r.nextTriggerAt)}`
              : status === 'DONE' && r.completedAt
              ? `Done on ${formatWhen(r.completedAt)}`
              : `Started: ${formatWhen(r.remindAt)}`}
            {r.repeatCount > 1 && ` · Repeats every ${r.intervalMinutes} min`}
            {' · App + Email + Push'}
          </div>

          <div className="reminder-card-actions">
            {status === 'ACTIVE' && (
              <>
                <button
                  type="button"
                  className="dc-btn-done"
                  disabled={isBusy}
                  onClick={() => handleMarkDone(r.id)}
                >
                  <Check size={15} />
                  Mark as done
                </button>
                <div className="reminder-snooze-group" role="group" aria-label="Snooze reminder">
                  <span className="reminder-snooze-label">
                    <Clock size={13} /> Snooze:
                  </span>
                  <button
                    type="button"
                    className="dc-btn-chip"
                    disabled={isBusy}
                    onClick={() => handleSnooze(r.id, '10m')}
                  >
                    10m
                  </button>
                  <button
                    type="button"
                    className="dc-btn-chip"
                    disabled={isBusy}
                    onClick={() => handleSnooze(r.id, '1h')}
                  >
                    1h
                  </button>
                  <button
                    type="button"
                    className="dc-btn-chip"
                    disabled={isBusy}
                    onClick={() => handleSnooze(r.id, 'tomorrow')}
                  >
                    Tomorrow
                  </button>
                </div>
                <button
                  type="button"
                  className="dc-btn-outline"
                  disabled={isBusy}
                  onClick={() => handleCancel(r.id)}
                >
                  <XCircle size={15} />
                  Cancel
                </button>
              </>
            )}

            {status === 'DONE' && (
              <button
                type="button"
                className="dc-btn-outline"
                disabled={isBusy}
                onClick={() => handleUndo(r.id)}
              >
                <RotateCcw size={15} />
                Undo
              </button>
            )}

            {deliveries.length > 0 && (
              <button
                type="button"
                className="dc-btn-outline"
                onClick={() =>
                  setOpenDeliveries((prev) => ({ ...prev, [r.id]: !prev[r.id] }))
                }
              >
                Delivery status ({deliveries.length})
                {deliveriesOpen ? <ChevronUp size={15} /> : <ChevronDown size={15} />}
              </button>
            )}

            <button
              type="button"
              className="dc-btn-danger"
              disabled={isBusy}
              onClick={() => handleDelete(r.id)}
            >
              <Trash2 size={15} />
              Delete
            </button>
          </div>

          {deliveriesOpen && deliveries.length > 0 && (
            <div className="reminder-deliveries-box">
              {deliveries.map((d) => (
                <div className="reminder-delivery-row" key={d.id}>
                  <div className="reminder-delivery-info">
                    <span className="reminder-delivery-occ">
                      #{d.occurrenceNumber}/{r.repeatCount}
                    </span>
                    <span className="reminder-delivery-channel">{d.channel}</span>
                    <span className={`reminder-delivery-pill ${deliveryStatusClass(d.status)}`}>
                      {d.status}
                    </span>
                    {d.provider && (
                      <span className="reminder-delivery-provider">via {d.provider}</span>
                    )}
                    {d.attemptedAt && (
                      <span className="reminder-delivery-time">
                        {formatWhen(d.attemptedAt)}
                      </span>
                    )}
                    {d.lastError && (
                      <span className="reminder-delivery-err" title={d.lastError}>
                        {d.lastError}
                      </span>
                    )}
                  </div>
                  {(d.status === 'FAILED' || d.channel === 'EMAIL') &&
                    status !== 'DONE' &&
                    status !== 'CANCELLED' &&
                    d.status !== 'SENT' &&
                    d.status !== 'PENDING' && (
                      <button
                        type="button"
                        className="dc-btn-chip"
                        disabled={isBusy}
                        onClick={() => handleResend(r.id, d.id)}
                      >
                        <RefreshCw size={12} />
                        Resend
                      </button>
                    )}
                </div>
              ))}
            </div>
          )}
        </div>
      </article>
    );
  }

  return (
    <main className="dc-page">
      <div className="dc-page-head">
        <div>
          <span className="dc-eyebrow">ALERTS & SCHEDULING</span>
          <h1>Reminders</h1>
          <p>
            Set scheduled reminders with repeat count — sends in-app, email, and push notifications with delivery tracking.
          </p>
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

        <section className="reminders-list-col">
          <h3 style={{ margin: '0 0 12px' }}>Active Reminders ({activeList.length})</h3>
          {loading ? (
            <p style={{ color: 'var(--text-muted)', fontSize: 14 }}>Loading reminders...</p>
          ) : activeList.length ? (
            activeList.map(renderReminderCard)
          ) : (
            <div className="dc-card" style={{ padding: 24, textAlign: 'center', color: 'var(--text-muted)', marginBottom: 20 }}>
              No active reminders scheduled. Create one on the left to receive alerts.
            </div>
          )}

          {completedList.length > 0 && (
            <div className="reminders-completed-section">
              <h3 style={{ margin: '18px 0 12px' }}>
                Completed & Stopped ({completedList.length})
              </h3>
              {completedList.map(renderReminderCard)}
            </div>
          )}
        </section>
      </div>
    </main>
  );
}
