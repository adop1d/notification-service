const LABELS = {
  connecting: 'Connecting…',
  connected: 'Connected',
  reconnecting: 'Reconnecting…',
  disconnected: 'Disconnected',
};

export default function ConnectionBadge({ state }) {
  if (!LABELS[state]) return null;
  return (
    <span className={`connection-badge connection-${state}`} role="status">
      {LABELS[state]}
    </span>
  );
}
