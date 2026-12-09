import { useEffect } from 'react';
import { createPortal } from 'react-dom';

let openModalCount = 0;
let savedBodyOverflow = '';

export default function Modal({
  open,
  onClose,
  busy = false,
  className = '',
  backdropClassName = '',
  ariaLabel,
  ariaLabelledBy,
  zIndex = 650,
  children,
}) {
  useEffect(() => {
    if (!open) return undefined;

    if (openModalCount === 0) {
      savedBodyOverflow = document.body.style.overflow || '';
      document.body.style.overflow = 'hidden';
    }
    openModalCount += 1;

    function handleKeyDown(e) {
      if (e.key === 'Escape' && !busy && typeof onClose === 'function') {
        onClose();
      }
    }
    document.addEventListener('keydown', handleKeyDown);

    return () => {
      document.removeEventListener('keydown', handleKeyDown);
      openModalCount = Math.max(0, openModalCount - 1);
      if (openModalCount === 0) {
        document.body.style.overflow = savedBodyOverflow;
      }
    };
  }, [open, busy, onClose]);

  if (!open) return null;

  return createPortal(
    <div
      className={`dc-modal-backdrop${backdropClassName ? ` ${backdropClassName}` : ''}`}
      style={{ zIndex }}
      role="presentation"
      onMouseDown={(e) => {
        if (e.target === e.currentTarget && !busy && typeof onClose === 'function') {
          onClose();
        }
      }}
    >
      <div
        className={`dc-card dc-modal-card${className ? ` ${className}` : ''}`}
        role="dialog"
        aria-modal="true"
        aria-label={ariaLabel}
        aria-labelledby={ariaLabelledBy}
        onMouseDown={(e) => e.stopPropagation()}
      >
        {children}
      </div>
    </div>,
    document.body
  );
}
