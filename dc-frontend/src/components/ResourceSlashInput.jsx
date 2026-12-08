import { useEffect, useMemo, useRef, useState } from 'react';
import { Paperclip, X } from 'lucide-react';
import { useResources } from '../context/ResourceContext';
import { uploadResourceWithProgress } from '../services/api';
import { useToast } from '../context/ToastContext';

const ALLOWED_EXTENSIONS = ['pdf', 'doc', 'docx', 'ppt', 'pptx', 'png', 'jpg', 'jpeg', 'webp', 'zip'];
const BLOCKED_EXECUTABLES = ['exe', 'bat', 'cmd', 'msi', 'sh', 'ps1', 'vbs', 'js', 'mjs', 'jar', 'com', 'scr', 'pif', 'dll', 'hta', 'cpl'];
const MAX_ATTACHMENT_BYTES = 20 * 1024 * 1024;

function findSlashMatch(text, cursorPos) {
  const before = (text || '').slice(0, cursorPos ?? (text || '').length);
  const match = before.match(/(?:^|\s)\/([^\s/]*)$/);
  if (!match) return null;
  const query = match[1] || '';
  const slashIndex = before.lastIndexOf('/');
  return { query, slashIndex, endIndex: cursorPos ?? before.length };
}

function validateAttachment(file) {
  const name = (file?.name || '').toLowerCase();
  const ext = name.includes('.') ? name.split('.').pop() : '';
  for (const bad of BLOCKED_EXECUTABLES) {
    if (ext === bad || name.includes(`.${bad}.`)) {
      return `Blocked security risk: "${file.name}" looks like an executable file.`;
    }
  }
  if (!ALLOWED_EXTENSIONS.includes(ext)) {
    return `"${file.name}" is not supported. Allowed: PDF, DOC/DOCX, PPT/PPTX, PNG, JPG, WEBP, ZIP.`;
  }
  if (file.size > MAX_ATTACHMENT_BYTES) {
    return `"${file.name}" exceeds the 20 MB attachment limit.`;
  }
  return null;
}

export default function ResourceSlashInput({
  value,
  onChange,
  taggedResources = [],
  onTagResource,
  onUntagResource,
  onSubmit,
  onDirectResourceEnter,
  placeholder = 'Type a message or / to list resources...',
  multiline = false,
  autoGrow = false,
  enterToSubmit = false,
  allowFileUpload = false,
  disabled = false,
  className = '',
  ariaLabel = 'Message input',
}) {
  const { resources, refreshResources } = useResources();
  const toast = useToast();
  const [cursorPos, setCursorPos] = useState(0);
  const [activeIndex, setActiveIndex] = useState(0);
  const [dismissed, setDismissed] = useState(false);
  const [dragOver, setDragOver] = useState(false);
  const [uploadProgress, setUploadProgress] = useState(null); // { name, percent }
  const fieldRef = useRef(null);
  const fileInputRef = useRef(null);

  useEffect(() => {
    if (!autoGrow || !fieldRef.current) return;
    const el = fieldRef.current;
    el.style.height = 'auto';
    el.style.height = `${Math.min(el.scrollHeight, 168)}px`;
  }, [value, autoGrow]);

  const slashState = useMemo(() => findSlashMatch(value, cursorPos), [value, cursorPos]);

  const suggestions = useMemo(() => {
    if (!slashState || dismissed) return [];
    const q = slashState.query.trim().toLowerCase();
    return resources
      .filter((r) => {
        if (!q) return true;
        return [r.title, r.originalFilename, r.uploaderName]
          .filter(Boolean)
          .join(' ')
          .toLowerCase()
          .includes(q);
      })
      .slice(0, 10);
  }, [resources, slashState, dismissed]);

  const isOpen = Boolean(slashState && !dismissed);
  const clampedIndex = Math.min(activeIndex, Math.max(suggestions.length - 1, 0));

  async function processDeviceFiles(fileList) {
    if (!allowFileUpload || disabled || !fileList?.length) return;
    const files = Array.from(fileList);
    for (const file of files) {
      const validationErr = validateAttachment(file);
      if (validationErr) {
        toast.error(validationErr);
        continue;
      }
      const cleanTitle = file.name.replace(/\.[^.]+$/, '') || file.name;
      try {
        setUploadProgress({ name: file.name, percent: 5 });
        const result = await uploadResourceWithProgress({
          title: cleanTitle,
          file,
          onProgress: (percent) => setUploadProgress({ name: file.name, percent }),
        });
        const saved = result?.resource;
        if (saved && onTagResource && !taggedResources.some((r) => r.id === saved.id)) {
          onTagResource(saved);
        }
        await refreshResources();
        toast.success(`Attached "${file.name}"`);
      } catch (err) {
        toast.error(err?.message || `Failed to upload ${file.name}`);
      } finally {
        setUploadProgress(null);
      }
    }
    if (fileInputRef.current) {
      fileInputRef.current.value = '';
    }
  }

  function handleTextChange(e) {
    setDismissed(false);
    setActiveIndex(0);
    setCursorPos(e.target.selectionStart ?? e.target.value.length);
    onChange(e.target.value);
  }

  function triggerSlashButton() {
    if (disabled) return;
    const needsSpace = value.length > 0 && !/\s$/.test(value);
    const next = `${value}${needsSpace ? ' ' : ''}/`;
    onChange(next);
    setDismissed(false);
    setActiveIndex(0);
    setCursorPos(next.length);
    window.setTimeout(() => {
      if (fieldRef.current) {
        fieldRef.current.focus();
        fieldRef.current.setSelectionRange(next.length, next.length);
      }
    }, 0);
  }

  function applySelection(resource) {
    if (!slashState) return;
    const before = value.slice(0, slashState.slashIndex);
    const after = value.slice(slashState.endIndex);

    if (onDirectResourceEnter && before.trim() === '' && after.trim() === '') {
      onChange('');
      setDismissed(true);
      onDirectResourceEnter(resource);
      return;
    }

    const inserted = onTagResource ? '' : `/${resource.title} `;
    const nextValue = `${before}${inserted}${after}`.replace(/\s{2,}/g, ' ');
    onChange(nextValue);
    if (onTagResource && !taggedResources.some((r) => r.id === resource.id)) {
      onTagResource(resource);
    }
    setDismissed(true);
  }

  function handleKeyDown(e) {
    if (isOpen) {
      if (suggestions.length > 0 && e.key === 'ArrowDown') {
        e.preventDefault();
        setActiveIndex((prev) => (prev + 1) % suggestions.length);
        return;
      }
      if (suggestions.length > 0 && e.key === 'ArrowUp') {
        e.preventDefault();
        setActiveIndex((prev) => (prev - 1 + suggestions.length) % suggestions.length);
        return;
      }
      if (suggestions.length > 0 && e.key === 'Tab') {
        e.preventDefault();
        applySelection(suggestions[clampedIndex]);
        return;
      }
      if (suggestions.length > 0 && e.key === 'Enter' && !e.shiftKey) {
        e.preventDefault();
        applySelection(suggestions[clampedIndex]);
        return;
      }
      if (e.key === 'Escape') {
        e.preventDefault();
        setDismissed(true);
        return;
      }
    }

    if (e.key === 'Enter' && !e.shiftKey && (!multiline || enterToSubmit) && onSubmit) {
      e.preventDefault();
      onSubmit();
    } else if (e.key === 'Enter' && (e.ctrlKey || e.metaKey) && multiline && onSubmit) {
      e.preventDefault();
      onSubmit();
    }
  }

  const InputTag = multiline ? 'textarea' : 'input';
  const fieldClass = [
    'slash-field',
    multiline ? 'is-textarea' : '',
    autoGrow ? 'is-autogrow' : '',
    allowFileUpload ? 'has-attach-btn' : '',
  ]
    .filter(Boolean)
    .join(' ');

  return (
    <div
      className={`slash-input-wrap${dragOver ? ' is-drag-over' : ''} ${className}`}
      onDragOver={(e) => {
        if (!allowFileUpload || disabled) return;
        e.preventDefault();
        setDragOver(true);
      }}
      onDragLeave={() => setDragOver(false)}
      onDrop={(e) => {
        if (!allowFileUpload || disabled) return;
        e.preventDefault();
        setDragOver(false);
        processDeviceFiles(e.dataTransfer?.files);
      }}
    >
      {isOpen && (
        <div className="slash-dropdown" role="listbox" aria-label="Resources list">
          <div className="slash-dropdown-head">
            <span>
              {slashState.query
                ? `Resources matching "/${slashState.query}"`
                : `All Resources (${resources.length})`}
            </span>
            <small>{suggestions.length ? 'Enter or click to select' : 'Esc to close'}</small>
          </div>
          {suggestions.length > 0 ? (
            suggestions.map((res, idx) => (
              <button
                key={res.id}
                type="button"
                role="option"
                aria-selected={idx === clampedIndex}
                className={`slash-option${idx === clampedIndex ? ' active' : ''}`}
                onMouseDown={(ev) => {
                  ev.preventDefault();
                  applySelection(res);
                }}
              >
                <strong>{res.title}</strong>
                <small>{res.originalFilename}</small>
              </button>
            ))
          ) : (
            <div className="slash-empty">
              {resources.length === 0
                ? 'No resources uploaded yet. Attach a file or upload one first.'
                : `No resources match "/${slashState.query}".`}
            </div>
          )}
        </div>
      )}

      {taggedResources.length > 0 && (
        <div className="slash-attached-row">
          {taggedResources.map((res) => (
            <span className="resource-chip" key={res.id} title={res.title}>
              <Paperclip size={14} strokeWidth={2.1} className="resource-chip-icon" aria-hidden="true" />
              <span className="resource-chip-label">{res.title}</span>
              {onUntagResource && (
                <button
                  type="button"
                  className="resource-chip-remove"
                  aria-label={`Remove ${res.title}`}
                  onClick={() => onUntagResource(res.id)}
                  disabled={disabled}
                >
                  <X size={13} strokeWidth={2.4} />
                </button>
              )}
            </span>
          ))}
        </div>
      )}

      {uploadProgress && (
        <div className="slash-upload-progress" role="status">
          <span>Uploading {uploadProgress.name} ({uploadProgress.percent}%)</span>
          <div className="slash-progress-track">
            <div className="slash-progress-bar" style={{ width: `${uploadProgress.percent}%` }} />
          </div>
        </div>
      )}

      <div className="slash-field-shell">
        <InputTag
          ref={fieldRef}
          className={fieldClass}
          type={multiline ? undefined : 'text'}
          rows={multiline ? (autoGrow ? 1 : 3) : undefined}
          value={value}
          onChange={handleTextChange}
          onClick={(e) => setCursorPos(e.target.selectionStart ?? value.length)}
          onKeyUp={(e) => setCursorPos(e.target.selectionStart ?? value.length)}
          onKeyDown={handleKeyDown}
          placeholder={placeholder}
          disabled={disabled || Boolean(uploadProgress)}
          aria-label={ariaLabel}
        />
        <div className="slash-field-actions">
          {allowFileUpload && (
            <>
              <input
                ref={fileInputRef}
                type="file"
                multiple
                accept=".pdf,.doc,.docx,.ppt,.pptx,.png,.jpg,.jpeg,.webp,.zip,image/*"
                hidden
                onChange={(e) => processDeviceFiles(e.target.files)}
              />
              <button
                type="button"
                className="slash-trigger-btn"
                onClick={() => fileInputRef.current?.click()}
                disabled={disabled || Boolean(uploadProgress)}
                title="Attach file from device"
                aria-label="Attach file from device"
              >
                <Paperclip size={15} strokeWidth={2.2} />
              </button>
            </>
          )}
          <button
            type="button"
            className="slash-trigger-btn"
            onClick={triggerSlashButton}
            disabled={disabled || Boolean(uploadProgress)}
            title="Attach existing resource with /"
            aria-label="Attach existing resource with /"
          >
            /
          </button>
        </div>
      </div>
    </div>
  );
}
