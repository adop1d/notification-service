import { formatLocalTime } from '../format.js';
import { useLocale } from '../i18n.jsx';
import { statusIcon, utilityIcon } from './icons.jsx';

/* Ledger row: title-first hierarchy, status stamp, scheduled/delivered
   metadata, localized technical disclosure, cancel action, row busy/error
   state, and background-only live highlight. */
export default function NotificationItem({
  notification,
  rowState = {},
  highlighted = false,
  onCancel,
}) {
  const { locale, copy } = useLocale();
  const cancellable =
    notification.status === 'scheduled' || notification.status === 'sending';
  const statusLabelText = copy.statusLabel(notification.status);
  const icon = statusIcon(notification.status);

  const handleCancel = (event) => {
    event.preventDefault();
    onCancel?.(notification);
  };

  return (
    <article
      className={`notification-item ${rowState.busy ? 'notification-item--busy' : ''} ${rowState.error ? 'notification-item--error' : ''} ${highlighted ? 'notification-item--highlight' : ''}`}
      data-notification-id={notification.id}
      tabIndex={-1}
    >
      <div className="notification-item__head">
        <h3 className="notification-item__title">{notification.title}</h3>
        <div
          className={`notification-item__status notification-item__status--${notification.status || 'unknown'}`}
        >
          {icon}
          <span className="notification-item__status-label">{statusLabelText}</span>
        </div>
      </div>

      {notification.body && (
        <p className="notification-item__body">{notification.body}</p>
      )}

      <div className="notification-item__footer">
        <dl className="notification-item__times">
          <div className="notification-item__time">
            <dt>
              {utilityIcon('clock', 14, 'notification-item__time-icon')}
              {copy.CARD_SCHEDULED}
            </dt>
            <dd>
              {notification.scheduledAt ? (
                <time dateTime={notification.scheduledAt}>
                  {formatLocalTime(notification.scheduledAt, { locale })}
                </time>
              ) : (
                copy.placeholder('scheduledAt')
              )}
            </dd>
          </div>
          {notification.deliveredAt && (
            <div className="notification-item__time notification-item__time--delivered">
              <dt>
                {utilityIcon('check-circle', 14, 'notification-item__time-icon')}
                {copy.CARD_DELIVERED}
              </dt>
              <dd>
                <time dateTime={notification.deliveredAt}>
                  {formatLocalTime(notification.deliveredAt, { locale })}
                </time>
              </dd>
            </div>
          )}
        </dl>

        <div className="notification-item__actions">
          <details className="notification-item__details">
            <summary className="notification-item__summary">{copy.DETAILS_LABEL}</summary>
          </details>

          {cancellable && (
            <button
              type="button"
              className="notification-item__cancel"
              disabled={rowState.busy}
              onClick={handleCancel}
              aria-label={copy.cancelAria(notification.title)}
            >
              {rowState.busy ? copy.ACTION_PROCESSING : copy.ACTION_CANCEL}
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

        <dl className="notification-item__meta">
          <dt>{copy.DETAILS_CHANNEL}</dt>
          <dd>{copy.channelLabel(notification.channel)}</dd>
          <dt>{copy.DETAILS_STATUS}</dt>
          <dd>{notification.status}</dd>
          <dt>{copy.DETAILS_ATTEMPTS}</dt>
          <dd>
            {notification.attempts !== null && notification.attempts !== undefined
              ? `${notification.attempts}/${notification.maxAttempts}`
              : copy.placeholder('attempts')}
          </dd>
          <dt>{copy.DETAILS_DELIVERED}</dt>
          <dd>
            {notification.deliveredAt
              ? formatLocalTime(notification.deliveredAt, { locale })
              : copy.placeholder('deliveredAt')}
          </dd>
          {notification.errorMessage && (
            <>
              <dt>{copy.DETAILS_ERROR}</dt>
              <dd>{notification.errorMessage}</dd>
            </>
          )}
          {notification.errorCode && (
            <>
              <dt>{copy.DETAILS_ERROR_CODE}</dt>
              <dd>{notification.errorCode}</dd>
            </>
          )}
          <dt>{copy.DETAILS_ID}</dt>
          <dd>
            {notification.temporalWorkflowId || copy.placeholder('workflow')}
          </dd>
        </dl>
      </div>
    </article>
  );
}
