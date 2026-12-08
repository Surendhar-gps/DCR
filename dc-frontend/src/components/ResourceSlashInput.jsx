import { useMemo, useState } from 'react';
import { useResources } from '../context/ResourceContext';

function findSlashMatch(text, cursorPos) {
  const before = (text || '').slice(0, cursorPos ?? (text || '').length);
  const match = before.match(/(?:^|\s)\/([^\s/]*)$/);
  if (!match) return null;
  const query = match[1] || '';
  const slashIndex = before.lastIndexOf('/');
  return { query, slashIndex, endIndex: cursorPos ?? before.length };
}

export default function ResourceSlashInput({
  value,
  onChange,
  taggedResources = [],
  onTagResource,
  onUntagResource,
  onSubmit,
  onDirectResourceEnter,
  placeholder = 'Type a message or / to tag a resource...',
  multiline = false,
  disabled = false,
  className = '',
  ariaLabel = 'Message input',
}) {
  const { resources } = useResources();
  const [cursorPos, setCursorPos] = useState(0);
  const [activeIndex, setActiveIndex] = useState(0);
  const [dismissed, setDismissed] = useState(false);

  const slashState = useMemo(() => findSlashMatch(value, cursorPos), [value, cursorPos]);

  const suggestions = useMemo(() => {
    if (!slashState || dismissed) return [];
    const q = slashState.query.trim().toLowerCase();
    return resources
      .filter((r) => {
        if (!q) return true;
        return [r.title, r.originalFilename]
          .filter(Boolean)
          .join(' ')
          .toLowerCase()
          .includes(q);
      })
      .slice(0, 7);
  }, [resources, slashState, dismissed]);

  const isOpen = Boolean(slashState && !dismissed && suggestions.length > 0);
  const clampedIndex = Math.min(activeIndex, Math.max(suggestions.length - 1, 0));

  function handleTextChange(e) {
    setDismissed(false);
    setActiveIndex(0);
    setCursorPos(e.target.selectionStart ?? e.target.value.length);
    onChange(e.target.value);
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
      if (e.key === 'ArrowDown') {
        e.preventDefault();
        setActiveIndex((prev) => (prev + 1) % suggestions.length);
        return;
      }
      if (e.key === 'ArrowUp') {
        e.preventDefault();
        setActiveIndex((prev) => (prev - 1 + suggestions.length) % suggestions.length);
        return;
      }
      if (e.key === 'Tab') {
        e.preventDefault();
        applySelection(suggestions[clampedIndex]);
        return;
      }
      if (e.key === 'Enter' && !e.shiftKey) {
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

    if (e.key === 'Enter' && !e.shiftKey && !multiline && onSubmit) {
      e.preventDefault();
      onSubmit();
    } else if (e.key === 'Enter' && (e.ctrlKey || e.metaKey) && multiline && onSubmit) {
      e.preventDefault();
      onSubmit();
    }
  }

  const InputTag = multiline ? 'textarea' : 'input';

  return (
    <div className={`slash-input-wrap ${className}`}>
      {isOpen && (
        <div className="slash-dropdown" role="listbox" aria-label="Tag a resource">
          <div className="slash-dropdown-head">
            <span>Resources matching “/{slashState.query}”</span>
            <small>Enter or click to select</small>
          </div>
          {suggestions.map((res, idx) => (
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
              <strong>/{res.title}</strong>
              <small>{res.originalFilename}</small>
            </button>
          ))}
        </div>
      )}

      {taggedResources.length > 0 && (
        <div className="slash-attached-row">
          {taggedResources.map((res) => (
            <span className="slash-attached-chip" key={res.id}>
              <span>/{res.title}</span>
              {onUntagResource && (
                <button
                  type="button"
                  aria-label={`Remove ${res.title}`}
                  onClick={() => onUntagResource(res.id)}
                >
                  ×
                </button>
              )}
            </span>
          ))}
        </div>
      )}

      <InputTag
        className={`slash-field${multiline ? ' is-textarea' : ''}`}
        type={multiline ? undefined : 'text'}
        rows={multiline ? 3 : undefined}
        value={value}
        onChange={handleTextChange}
        onClick={(e) => setCursorPos(e.target.selectionStart ?? value.length)}
        onKeyUp={(e) => setCursorPos(e.target.selectionStart ?? value.length)}
        onKeyDown={handleKeyDown}
        placeholder={placeholder}
        disabled={disabled}
        aria-label={ariaLabel}
      />
    </div>
  );
}
