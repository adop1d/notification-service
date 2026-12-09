import { formatLocalTime, placeholder } from '../format.js';
import { statusLabel } from '../copy.js';
import { statusIcon } from './icons.jsx';

/* Ledger row: title-first hierarchy, status stamp, scheduled/delivered
   metadata, "Detalles técnicos" disclosure, cancel action, row busy/error
   state, and background-only live highlight. */
export default function NotificationItem({
  notification,
  rowState = {},
  highlighted = false,
  onCancel,
}) {
  const cancellable =
    notification.status === 'scheduled' || notification.status === 'sending';
  const statusLabelText = statusLabel(notification.status);
  const icon = statusIcon(notification.status);

  const handleCancel = (event) => {
    event.preventDefault();
    onCancel?.(notification);
  };

  return (
    <article
      className={`notification-item ${rowState.busy ? 'notification-item--busy' : ''} ${rowState.error ? 'notification-item--error' : ''} ${highlighted ? 'notification-item--highlight' : ''}`}
    >
      <div className="notification-item__columns">
        <div className="notification-item__main">
          <h3 className="notification-item__title">{notification.title}</h3>
          <div
            className={`notification-item__status notification-item__status--${notification.status || 'unknown'}`}
          >
            {icon}
            <span className="notification-item__status-label">{statusLabelText}</span>
          </div>
          <div className="notification-item__times">
            <time className="notification-item__time">
              {notification.scheduledAt
                ? formatLocalTime(notification.scheduledAt)
                : placeholder('scheduledAt')}
            </time>
            {notification.deliveredAt && (
              <time className="notification-item__time notification-item__time--delivered">
                {formatLocalTime(notification.deliveredAt)}
              </time>
            )}
          </div>
        </div>

        <details className="notification-item__details">
          <summary className="notification-item__summary">Detalles técnicos</summary>
          <dl className="notification-item__meta">
            <dt>Estado</dt>
            <dd>{notification.status}</dd>
            <dt>Intentos</dt>
            <dd>
              {notification.attempts !== null && notification.attempts !== undefined
                ? `${notification.attempts}/${notification.maxAttempts}`
                : placeholder('attempts')}
            </dd>
            <dt>Entregado</dt>
            <dd>
              {notification.deliveredAt
                ? formatLocalTime(notification.deliveredAt)
                : placeholder('deliveredAt')}
            </dd>
            <dt>Identificador</dt>
            <dd>
              {notification.temporalWorkflowId || placeholder('workflow')}
            </dd>
          </dl>
        </details>
      </div>

      <div className="notification-item__actions">
        {cancellable && (
          <button
            type="button"
            className="notification-item__cancel"
            disabled={rowState.busy}
            onClick={handleCancel}
            aria-label={`Cancelar ${notification.title}`}
          >
            {rowState.busy ? 'Procesando…' : 'Cancelar'}
          </button>
        )}
        {rowState.error && (
          <span className="notification-item__error" role="alert">
            {rowState.error}
          </span>
        )}
        {rowState.notice && (
          <span className="notification-item__notice">{rowState.notice}</span>
        )}
      </div>
    </article>
  );
}
