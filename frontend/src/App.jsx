import { useRef, useState } from 'react';
import { listNotifications, getNotification, cancelNotification } from './api.js';
import { applyFilters, rangeError, isFiltering, upsertById } from './filters.js';
import { useNotificationSocket } from './useNotificationSocket.js';
import ScheduleForm from './components/ScheduleForm.jsx';
import NotificationList from './components/NotificationList.jsx';
import ConnectionBadge from './components/ConnectionBadge.jsx';

const EMPTY_FILTERS = { status: 'all', from: '', to: '' };

export default function App() {
  const [userIdInput, setUserIdInput] = useState('');
  const [userId, setUserId] = useState('');
  const [notifications, setNotifications] = useState([]);
  const [loading, setLoading] = useState(false);
  const [listError, setListError] = useState(null);
  const [filters, setFilters] = useState(EMPTY_FILTERS);
  const [rowStates, setRowStates] = useState({});
  const [notice, setNotice] = useState(null);
  const currentUser = useRef('');

  const load = async (uid) => {
    if (!uid) return;
    setLoading(true);
    setListError(null);
    const response = await listNotifications(uid);
    if (uid !== currentUser.current) return;
    if (response.ok) {
      setNotifications(response.data);
    } else {
      setNotifications([]);
      setListError(response.error);
    }
    setLoading(false);
  };

  const connectionState = useNotificationSocket(
    userId,
    (message) => {
      setNotifications((previous) =>
        upsertById(previous, { ...message, status: message.status || 'delivered' }),
      );
    },
    () => load(currentUser.current),
  );

  const applyUser = (event) => {
    event.preventDefault();
    const trimmed = userIdInput.trim();
    if (!trimmed) return;
    currentUser.current = trimmed;
    setUserId(trimmed);
    setNotifications([]);
    setRowStates({});
    setNotice(null);
    load(trimmed);
  };

  const setRowState = (id, state) => {
    setRowStates((previous) => ({ ...previous, [id]: state }));
  };

  const handleCancel = async (notification) => {
    setRowState(notification.id, { busy: true });
    const response = await cancelNotification(notification.id);

    if (response.ok) {
      setNotifications((previous) =>
        previous.map((item) =>
          item.id === notification.id ? { ...item, status: 'cancelled' } : item,
        ),
      );
      setRowState(notification.id, { notice: 'Notification cancelled' });
      return;
    }

    if (response.status === 400) {
      setRowState(notification.id, {
        error: `This notification can no longer be cancelled. ${response.error || ''}`.trim(),
      });
      const fresh = await getNotification(notification.id);
      if (fresh.ok) {
        setNotifications((previous) => upsertById(previous, fresh.data));
      }
      return;
    }

    setRowState(notification.id, { error: response.error || 'Cancel failed' });
  };

  const filterError = rangeError(filters);
  const visible = applyFilters(notifications, filters);
  const filtersActive = isFiltering(filters);

  return (
    <main className="app">
      <header className="user-bar">
        <form onSubmit={applyUser}>
          <label htmlFor="user-id">User ID</label>
          <input
            id="user-id"
            value={userIdInput}
            onChange={(event) => setUserIdInput(event.target.value)}
          />
          <button type="submit">Apply</button>
        </form>
        <ConnectionBadge state={connectionState} />
      </header>

      {notice && <p className="notice">{notice}</p>}

      <ScheduleForm
        userId={userId}
        onScheduled={(notification) => {
          setNotifications((previous) => upsertById(previous, notification));
        }}
      />

      <section className="filters">
        <label htmlFor="filter-status">Status</label>
        <select
          id="filter-status"
          value={filters.status}
          onChange={(event) => setFilters({ ...filters, status: event.target.value })}
        >
          <option value="all">All statuses</option>
          <option value="scheduled">scheduled</option>
          <option value="sending">sending</option>
          <option value="delivered">delivered</option>
          <option value="failed">failed</option>
          <option value="cancelled">cancelled</option>
        </select>

        <label htmlFor="filter-from">From</label>
        <input
          id="filter-from"
          type="datetime-local"
          value={filters.from}
          onChange={(event) => setFilters({ ...filters, from: event.target.value })}
        />

        <label htmlFor="filter-to">To</label>
        <input
          id="filter-to"
          type="datetime-local"
          value={filters.to}
          onChange={(event) => setFilters({ ...filters, to: event.target.value })}
        />

        <button type="button" onClick={() => setFilters(EMPTY_FILTERS)}>
          Clear filters
        </button>
      </section>
      {filterError && <p role="alert" className="error">{filterError}</p>}

      <NotificationList
        notifications={visible}
        loading={loading}
        error={listError}
        filtersActive={filtersActive}
        onRetry={() => load(currentUser.current)}
        onCancel={handleCancel}
        rowStates={rowStates}
      />
    </main>
  );
}
