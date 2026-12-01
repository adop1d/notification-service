const formatTime = (iso) => (iso ? new Date(iso).toLocaleString() : '—');

export default function NotificationList({
  notifications,
  loading,
  error,
  filtersActive,
  onRetry,
  onCancel,
  rowStates = {},
}) {
  if (loading) {
    return <p className="state">Loading notifications…</p>;
  }
  if (error) {
    return (
      <div className="state">
        <p role="alert" className="error">{error}</p>
        <button type="button" onClick={onRetry}>Retry</button>
      </div>
    );
  }
  if (!notifications || notifications.length === 0) {
    return (
      <p className="state">
        {filtersActive
          ? 'No notifications match the current filters.'
          : 'No notifications yet.'}
      </p>
    );
  }

  return (
    <table className="notification-list">
      <thead>
        <tr>
          <th>Status</th>
          <th>Title</th>
          <th>Attempts</th>
          <th>Scheduled</th>
          <th>Delivered</th>
          <th>Workflow</th>
          <th>Actions</th>
        </tr>
      </thead>
      <tbody>
        {notifications.map((notification) => {
          const row = rowStates[notification.id] || {};
          const cancellable =
            notification.status === 'scheduled' || notification.status === 'sending';
          return (
            <tr key={notification.id}>
              <td>
                <span className={`status status-${notification.status}`}>
                  {notification.status}
                </span>
              </td>
              <td>{notification.title}</td>
              <td>{notification.attempts}/{notification.maxAttempts}</td>
              <td>{formatTime(notification.scheduledAt)}</td>
              <td>{formatTime(notification.deliveredAt)}</td>
              <td>{notification.temporalWorkflowId || '—'}</td>
              <td>
                {cancellable && (
                  <button type="button" onClick={() => onCancel?.(notification)} disabled={row.busy}>
                    Cancel
                  </button>
                )}
                {row.error && <span role="alert" className="row-error">{row.error}</span>}
                {row.notice && <span className="row-notice">{row.notice}</span>}
              </td>
            </tr>
          );
        })}
      </tbody>
    </table>
  );
}
