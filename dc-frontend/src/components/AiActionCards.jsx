import { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import {
  Bell,
  CalendarClock,
  Check,
  CheckCircle2,
  ExternalLink,
  FolderPlus,
  Pencil,
  Paperclip,
  RotateCcw,
  Trash2,
  X,
} from 'lucide-react';
import { cancelAiAction, deleteReminder, executeAiAction } from '../services/api';
import { useToast } from '../context/ToastContext';
import GroupBanner from './GroupBanner';

export function AiPendingActionCard({ pending, onConfirmed, onCancelled }) {
  const toast = useToast();
  const [busy, setBusy] = useState(false);
  const [editing, setEditing] = useState(false);
  const [error, setError] = useState('');
  const [editTitle, setEditTitle] = useState(
    pending?.editablePayload?.title || pending?.editablePayload?.name || ''
  );
  const [editDescription, setEditDescription] = useState(
    pending?.editablePayload?.description || ''
  );
  const [editWhen, setEditWhen] = useState(
    pending?.editablePayload?.remindAt || pending?.editablePayload?.dueAt || ''
  );
  const [editBannerColor, setEditBannerColor] = useState(
    pending?.editablePayload?.bannerColor || ''
  );

  if (!pending) return null;

  const isCreateGroup = pending.tool === 'create_group';
  const hasSchedule =
    pending.tool === 'assign_task' ||
    pending.tool === 'post_assignment' ||
    pending.tool === 'update_reminder';

  async function handleConfirm() {
    if (busy) return;
    setError('');
    setBusy(true);
    try {
      const edits = {};
      if (editing) {
        if (isCreateGroup) {
          if (editTitle.trim()) edits.name = editTitle.trim();
          edits.description = editDescription.trim();
          if (editBannerColor) edits.bannerColor = editBannerColor;
        } else {
          if (editTitle.trim()) edits.title = editTitle.trim();
          if (editDescription !== undefined) edits.description = editDescription.trim();
          if (editWhen.trim()) {
            if (pending.tool === 'update_reminder') {
              edits.remindAt = editWhen.trim();
            } else {
              edits.dueAt = editWhen.trim();
            }
          }
        }
      }
      const result = await executeAiAction(pending.actionId, edits);
      toast.success(result?.summary || 'Action completed.');
      onConfirmed?.(result);
    } catch (err) {
      const msg = err?.message || 'Unable to complete action.';
      setError(msg);
      toast.error(msg);
    } finally {
      setBusy(false);
    }
  }

  async function handleCancel() {
    if (busy) return;
    try {
      await cancelAiAction(pending.actionId);
    } catch {
      // Ignore cancel cleanup errors.
    }
    onCancelled?.();
  }

  const detailEntries = Object.entries(pending.details || {});

  return (
    <div className="ai-action-card is-pending" role="region" aria-label={pending.title}>
      {isCreateGroup && (
        <GroupBanner
          group={{
            name: editTitle || pending.editablePayload?.name,
            bannerColor1: pending.editablePayload?.bannerColor1,
            bannerColor2: pending.editablePayload?.bannerColor2,
            bannerPattern: pending.editablePayload?.bannerPattern,
            privateGroup: Boolean(pending.editablePayload?.privateGroup),
          }}
          variant="compact"
          title={editTitle || pending.editablePayload?.name}
          subtitle="Banner preview"
        />
      )}

      <div className="ai-action-card-head">
        <strong>{pending.title}</strong>
        <span className="ai-action-badge">Confirmation required</span>
      </div>

      <p className="ai-action-summary">{pending.summary}</p>

      {!editing ? (
        <>
          {detailEntries.length > 0 && (
            <dl className="ai-action-details">
              {detailEntries.map(([k, v]) => (
                <div key={k} className="ai-action-detail-row">
                  <dt>{k}</dt>
                  <dd>{String(v)}</dd>
                </div>
              ))}
            </dl>
          )}

          {pending.attachments?.length > 0 && (
            <div className="ai-action-attachments">
              {pending.attachments.map((att) => (
                <span key={att.id} className="resource-chip">
                  <Paperclip size={13} className="resource-chip-icon" aria-hidden="true" />
                  <span className="resource-chip-label">{att.title}</span>
                </span>
              ))}
            </div>
          )}
        </>
      ) : (
        <div className="ai-action-edit-fields">
          <label className="reminder-field">
            <span>{isCreateGroup ? 'Group Name' : 'Title'}</span>
            <input
              className="dc-input"
              value={editTitle}
              onChange={(e) => setEditTitle(e.target.value)}
            />
          </label>
          {(isCreateGroup || pending.tool === 'assign_task' || pending.tool === 'post_assignment') && (
            <label className="reminder-field">
              <span>Description</span>
              <input
                className="dc-input"
                value={editDescription}
                onChange={(e) => setEditDescription(e.target.value)}
                placeholder="Optional description"
              />
            </label>
          )}
          {hasSchedule && (
            <label className="reminder-field">
              <span>{pending.tool === 'update_reminder' ? 'Date & Time' : 'Due Date & Time'}</span>
              <input
                className="dc-input"
                type="datetime-local"
                value={editWhen.slice(0, 16)}
                onChange={(e) => setEditWhen(e.target.value)}
              />
            </label>
          )}
          {isCreateGroup && (
            <label className="reminder-field">
              <span>Banner Theme</span>
              <select
                className="dc-select"
                value={editBannerColor}
                onChange={(e) => setEditBannerColor(e.target.value)}
              >
                <option value="">Auto-generated</option>
                <option value="blue">Blue</option>
                <option value="indigo">Indigo</option>
                <option value="teal">Teal</option>
                <option value="emerald">Emerald</option>
                <option value="purple">Purple</option>
                <option value="rose">Rose</option>
                <option value="amber">Amber</option>
                <option value="slate">Slate</option>
              </select>
            </label>
          )}
        </div>
      )}

      {error && (
        <div className="dc-error" style={{ marginTop: 10 }}>
          {error}
        </div>
      )}

      <div className="ai-action-card-footer">
        <button
          type="button"
          className="dc-btn-primary"
          onClick={handleConfirm}
          disabled={busy}
        >
          <Check size={15} />
          <span>{busy ? 'Running...' : error ? 'Retry' : 'Confirm'}</span>
        </button>

        {pending.tool !== 'delete_group' && pending.tool !== 'delete_reminder' && (
          <button
            type="button"
            className="dc-btn-secondary"
            onClick={() => setEditing((v) => !v)}
            disabled={busy}
          >
            <Pencil size={14} />
            <span>{editing ? 'Done Editing' : 'Edit'}</span>
          </button>
        )}

        <button
          type="button"
          className="dc-btn-secondary"
          onClick={handleCancel}
          disabled={busy}
        >
          <X size={14} />
          <span>Cancel</span>
        </button>
      </div>
    </div>
  );
}

export function AiActionResultCard({ result, onUndone }) {
  const navigate = useNavigate();
  const toast = useToast();
  const [undoBusy, setUndoBusy] = useState(false);

  if (!result) return null;

  const isGroup = Boolean(result.group);
  const isReminder = result.type?.startsWith('REMINDER');
  const Icon = isReminder ? CalendarClock : isGroup ? FolderPlus : CheckCircle2;

  async function handleUndo() {
    if (!result.undoId || undoBusy) return;
    try {
      setUndoBusy(true);
      await deleteReminder(result.undoId);
      toast.info('Reminder undone and deleted.');
      onUndone?.(result.undoId);
    } catch (err) {
      toast.error(err?.message || 'Unable to undo reminder.');
    } finally {
      setUndoBusy(false);
    }
  }

  return (
    <div className="ai-action-card is-result" role="status">
      {result.group && (
        <GroupBanner
          group={result.group}
          variant="compact"
          title={result.group.name}
          subtitle={`${result.group.memberCount || 1} members · Code: ${result.group.inviteCode}`}
        />
      )}

      <div className="ai-action-card-head">
        <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
          <Icon size={17} className="ai-action-ok-icon" />
          <strong>{result.title}</strong>
        </div>
        <span className="ai-action-badge is-done">Done</span>
      </div>

      <p className="ai-action-summary">{result.summary}</p>

      {result.task?.attachments?.length > 0 && (
        <div className="ai-action-attachments">
          {result.task.attachments.map((att) => (
            <span key={att.id} className="resource-chip">
              <Paperclip size={13} className="resource-chip-icon" aria-hidden="true" />
              <span className="resource-chip-label">{att.title}</span>
            </span>
          ))}
        </div>
      )}

      <div className="ai-action-card-footer">
        {result.link && (
          <button
            type="button"
            className="dc-btn-secondary"
            onClick={() => navigate(result.link)}
          >
            <ExternalLink size={14} />
            <span>Open {isReminder ? 'Reminders' : isGroup ? 'Groups' : 'Page'}</span>
          </button>
        )}

        {result.undoId && !result.undone && (
          <button
            type="button"
            className="dc-btn-danger"
            onClick={handleUndo}
            disabled={undoBusy}
          >
            <Trash2 size={14} />
            <span>{undoBusy ? 'Undoing...' : 'Undo / Delete'}</span>
          </button>
        )}

        {result.undone && (
          <span className="ai-action-undone-note">
            <RotateCcw size={13} /> Removed
          </span>
        )}
      </div>
    </div>
  );
}
