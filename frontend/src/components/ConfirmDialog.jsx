import { useRef, useEffect, useCallback } from 'react';
import { useLocale } from '../i18n.jsx';

/* Native <dialog> confirmation with accessible name/description, safe initial
   focus, Tab containment, Escape close, focus return, and a busy/disabled
   state. */
export default function ConfirmDialog({
  open,
  title,
  description,
  onConfirm,
  onCancel,
  busy = false,
}) {
  const { copy } = useLocale();
  const dialogRef = useRef(null);
  const confirmRef = useRef(null);
  const cancelRef = useRef(null);
  const previousActiveElement = useRef(null);

  useEffect(() => {
    if (open && dialogRef.current) {
      // Capture the element that triggered the dialog so we can return focus.
      previousActiveElement.current = document.activeElement;
      // Safe initial focus on the safe/destructive-averse action (Conservar).
      cancelRef.current?.focus();
    } else if (!open && previousActiveElement.current) {
      previousActiveElement.current.focus();
      previousActiveElement.current = null;
    }
  }, [open]);

  const close = useCallback(() => {
    if (dialogRef.current?.close) dialogRef.current.close();
    if (previousActiveElement.current) {
      previousActiveElement.current.focus();
      previousActiveElement.current = null;
    }
  }, []);

  // Trap Tab inside the dialog.
  const handleKeyDown = (event) => {
    if (event.key === 'Escape') {
      event.preventDefault();
      onCancel?.();
      close();
      return;
    }
    if (event.key === 'Tab') {
      event.preventDefault();
      const focusables = dialogRef.current
        ? dialogRef.current.querySelectorAll(
            'button, [href], input, select, textarea, [tabindex]:not([disabled])',
          )
        : [];
      const first = focusables[0];
      const last = focusables[focusables.length - 1];
      if (document.activeElement === last && !event.shiftKey) {
        first?.focus();
      } else if (document.activeElement === first && event.shiftKey) {
        last?.focus();
      }
    }
  };

  return (
    <>
      <dialog
        ref={dialogRef}
        className="confirm-dialog"
        aria-labelledby="confirm-dialog-title"
        aria-describedby={description ? 'confirm-dialog-description' : undefined}
        open={open}
        onKeyDown={handleKeyDown}
        onCancel={(event) => {
          event.preventDefault();
          onCancel?.();
          close();
        }}
      >
        <div className="confirm-dialog__panel">
          <h2 id="confirm-dialog-title">{title}</h2>
          {description && (
            <p id="confirm-dialog-description" className="confirm-dialog__description">
              {description}
            </p>
          )}
          <div className="confirm-dialog__actions">
            <button
              ref={cancelRef}
              type="button"
              disabled={busy}
              onClick={(event) => {
                event.preventDefault();
                onCancel?.();
                close();
              }}
            >
              {copy.ACTION_KEEP}
            </button>
            <button
              ref={confirmRef}
              type="button"
              disabled={busy}
              onClick={(event) => {
                event.preventDefault();
                onConfirm?.();
                close();
              }}
            >
              {busy ? copy.ACTION_PROCESSING : copy.ACTION_CONFIRM}
            </button>
          </div>
        </div>
      </dialog>
      {open && (
        <div
          className="confirm-dialog__backdrop"
          onClick={(event) => {
            event.preventDefault();
            onCancel?.();
            close();
          }}
        />
      )}
    </>
  );
}
