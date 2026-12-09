import { useId, useRef, useState } from 'react';
import { utilityIcon } from './icons.jsx';
import { formatLocalTime } from '../format.js';
import {
  ACTION_RETRY_NOW,
  CONNECTION_DETAILS,
  CONNECTION_LABELS,
  CONNECTION_LAST_UPDATE,
  CONNECTION_PANEL_LABEL,
  CONNECTION_RETRY_COUNT,
} from '../copy.js';

const ICONS = {
  connecting: 'clock',
  connected: 'check',
  reconnecting: 'refresh',
  disconnected: 'wifi-off',
};

/* Compact live-status disclosure: text + icon, never color alone. The panel
   explains the state, shows the last successful connection, retry count, and
   manual retry. Escape closes it and returns focus to the badge. */
export default function ConnectionBadge({
  state,
  lastConnectedAt = null,
  retryCount = 0,
  onRetry,
}) {
  const [open, setOpen] = useState(false);
  const buttonRef = useRef(null);
  const panelId = useId();

  const label = CONNECTION_LABELS[state];
  if (!label) return null;

  const close = () => {
    setOpen(false);
    buttonRef.current?.focus();
  };

  return (
    <div className="connection">
      <button
        ref={buttonRef}
        type="button"
        className={`connection-badge connection-${state}`}
        aria-expanded={open}
        aria-controls={panelId}
        onClick={() => setOpen((value) => !value)}
      >
        {utilityIcon(ICONS[state], 16, 'connection-badge__icon')}
        <span>{label}</span>
      </button>

      {open && (
        <div
          id={panelId}
          className="connection-panel"
          role="group"
          aria-label={CONNECTION_PANEL_LABEL}
          onKeyDown={(event) => {
            if (event.key === 'Escape') {
              event.stopPropagation();
              close();
            }
          }}
        >
          <p>{CONNECTION_DETAILS[state]}</p>
          {lastConnectedAt ? (
            <p className="connection-panel__meta">
              {CONNECTION_LAST_UPDATE}{' '}
              <time dateTime={new Date(lastConnectedAt).toISOString()}>
                {formatLocalTime(lastConnectedAt)}
              </time>
            </p>
          ) : null}
          {retryCount > 0 ? (
            <p className="connection-panel__meta">
              {CONNECTION_RETRY_COUNT(retryCount)}
            </p>
          ) : null}
          {onRetry && (state === 'reconnecting' || state === 'disconnected') ? (
            <button type="button" onClick={onRetry}>
              {ACTION_RETRY_NOW}
            </button>
          ) : null}
        </div>
      )}
    </div>
  );
}
