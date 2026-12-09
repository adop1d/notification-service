import { useEffect, useRef, useState } from 'react';
import { configureApi, listNotifications, getNotification, cancelNotification } from './api.js';
import { applyFilters, rangeError, isFiltering, upsertById } from './filters.js';
import { configureSocket, useNotificationSocket } from './useNotificationSocket.js';
import { useAuth } from './auth/AuthProvider.jsx';
import FilterBar from './components/FilterBar.jsx';
import ConfirmDialog from './components/ConfirmDialog.jsx';
import ScheduleForm from './components/ScheduleForm.jsx';
import NotificationList from './components/NotificationList.jsx';
import ConnectionBadge from './components/ConnectionBadge.jsx';
import AppHeader from './components/AppHeader.jsx';
import InlineNotice from './components/InlineNotice.jsx';
import OfflineBanner from './components/OfflineBanner.jsx';
import {
  LIST_ERROR_HEADING,
  SESSION_EXPIRED,
  ANNOUNCE_CANCELLED,
  ANNOUNCE_DELIVERED,
  ANNOUNCE_ERROR_CANCEL,
  ANNOUNCE_ERROR_CANCEL_DELIVERED,
  ANNOUNCE_RECONNECTED,
} from './copy.js';
import { useAnnouncements } from './useAnnouncements.js';

const EMPTY_FILTERS = { status: 'all', from: '', to: '' };

export default function App({ config }) {
  const runtime = config || {
    apiBaseUrl: 'http://localhost:8080',
    wsBaseUrl: 'ws://localhost:8080',
  };
  const { enabled, sub, user, getToken, signOut } = useAuth();
  const userId = sub || 'local-user';
  const [notifications, setNotifications] = useState([]);
  const [hasLoaded, setHasLoaded] = useState(false);
  const [refreshing, setRefreshing] = useState(false);
  const [listError, setListError] = useState(null);
  const [filters, setFilters] = useState(EMPTY_FILTERS);
  const [rowStates, setRowStates] = useState({});
  const [cancelTarget, setCancelTarget] = useState(null);
  const [sessionExpired, setSessionExpired] = useState(false);
  const [formKey, setFormKey] = useState(0);
  const [online, setOnline] = useState(true);
  const [highlights, setHighlights] = useState({});
  const currentUser = useRef('');
  const loadedRef = useRef(false);
  const highlightTimers = useRef({});
  const previousConnection = useRef('idle');
  const { announce, politeMessage, assertiveMessage } = useAnnouncements();

  configureApi({
    baseUrl: runtime.apiBaseUrl,
    getToken: enabled ? getToken : null,
  });
  configureSocket({
    wsBaseUrl: runtime.wsBaseUrl,
    getToken: enabled ? getToken : null,
  });

  const load = async (uid) => {
    if (!uid) return;
    setRefreshing(true);
    const response = await listNotifications(uid);
    if (uid !== currentUser.current) return;
    if (response.ok) {
      setNotifications(response.data);
      setListError(null);
    } else if (loadedRef.current) {
      // Background refresh failure: keep the rows the user is reading.
      setListError(response.error);
    } else {
      setNotifications([]);
      setListError(response.error);
    }
    loadedRef.current = true;
    setHasLoaded(true);
    setRefreshing(false);
  };

  useEffect(() => {
    currentUser.current = userId;
    loadedRef.current = false;
    setNotifications([]);
    setRowStates({});
    setListError(null);
    setSessionExpired(false);
    setHasLoaded(false);
    load(userId);
  }, [userId]);

  useEffect(() => {
    const handleOnline = () => setOnline(true);
    const handleOffline = () => setOnline(false);
    window.addEventListener('online', handleOnline);
    window.addEventListener('offline', handleOffline);
    return () => {
      window.removeEventListener('online', handleOnline);
      window.removeEventListener('offline', handleOffline);
    };
  }, []);

  const connectionState = useNotificationSocket(
    userId,
    (message) => {
      if (!message || typeof message !== 'object') return;
      const next = { ...message, status: message.status || 'delivered' };
      setNotifications((previous) => upsertById(previous, next));
      if (!next.id) return;

      setHighlights((previous) => ({ ...previous, [next.id]: true }));
      clearTimeout(highlightTimers.current[next.id]);
      highlightTimers.current[next.id] = setTimeout(() => {
        setHighlights((previous) => {
          const copy = { ...previous };
          delete copy[next.id];
          return copy;
        });
      }, 600);

      if (next.status === 'delivered') {
        announce('polite', ANNOUNCE_DELIVERED(next.title || 'Notificación'), `${next.id}:delivered`);
      } else if (next.status === 'cancelled') {
        announce('polite', ANNOUNCE_CANCELLED(next.title || 'Notificación'), `${next.id}:cancelled`);
      }
    },
    () => load(currentUser.current),
  );

  useEffect(() => {
    const previous = previousConnection.current;
    previousConnection.current = connectionState.status;
    if (
      connectionState.status === 'connected' &&
      (previous === 'reconnecting' || previous === 'disconnected') &&
      connectionState.lastConnectedAt
    ) {
      announce(
        'polite',
        ANNOUNCE_RECONNECTED,
        `connection:${connectionState.lastConnectedAt}`,
      );
    }
  }, [connectionState.status, connectionState.lastConnectedAt]);

  useEffect(
    () => () => {
      Object.values(highlightTimers.current).forEach(clearTimeout);
    },
    [],
  );

  const setRowState = (id, state) => {
    setRowStates((previous) => ({ ...previous, [id]: state }));
  };

  const expireSession = () => {
    setSessionExpired(true);
    setRowStates({});
    setCancelTarget(null);
    setFormKey((key) => key + 1);
    if (enabled) signOut?.();
  };

  const handleCancel = (notification) => {
    setCancelTarget(notification);
  };

  const handleConfirmCancel = async (notification) => {
    setRowState(notification.id, { busy: true });
    const response = await cancelNotification(notification.id);

    if (response.ok) {
      setNotifications((previous) =>
        previous.map((item) =>
          item.id === notification.id ? { ...item, status: 'cancelled' } : item,
        ),
      );
      setRowState(notification.id, { notice: 'Notificación cancelada' });
      setCancelTarget(null);
      return;
    }

    if (response.status === 401) {
      expireSession();
      return;
    }

    if (response.status === 400) {
      setRowState(notification.id, { error: ANNOUNCE_ERROR_CANCEL_DELIVERED });
      const fresh = await getNotification(notification.id);
      if (fresh.ok) {
        setNotifications((previous) => upsertById(previous, fresh.data));
      }
      setCancelTarget(null);
      return;
    }

    setRowState(notification.id, { error: ANNOUNCE_ERROR_CANCEL });
    setCancelTarget(null);
  };

  const filterError = rangeError(filters);
  const visible = applyFilters(notifications, filters);
  const filtersActive = isFiltering(filters);

  return (
    <main id="main-content" className="app" tabIndex={-1}>
      <a href="#main-content" className="skip-link">
        Saltar al contenido principal
      </a>
      <AppHeader account={user?.email || userId}>
        <ConnectionBadge
          state={connectionState.status}
          lastConnectedAt={connectionState.lastConnectedAt}
          retryCount={connectionState.retryCount}
          onRetry={connectionState.retryNow}
        />
      </AppHeader>

      <div className="page-head">
        <h1 className="page-title">Registro de envíos</h1>
        <p className="page-intro">Programa un envío y sigue su entrega en tiempo real.</p>
      </div>

      <div className="live-regions">
        <span aria-live="polite" aria-atomic="true" className="sr-only" id="polite-announcements">
          {politeMessage}
        </span>
        <span aria-live="assertive" aria-atomic="true" className="sr-only" id="assertive-announcements">
          {assertiveMessage}
        </span>
      </div>

      {sessionExpired && <InlineNotice kind="error">{SESSION_EXPIRED}</InlineNotice>}
      {(!online ||
        connectionState.status === 'reconnecting' ||
        connectionState.status === 'disconnected') && (
        <OfflineBanner
          reconnecting={connectionState.status === 'reconnecting'}
          onRetry={() => {
            connectionState.retryNow?.();
            load(currentUser.current);
          }}
        />
      )}

      <div className="workspace">
        <ScheduleForm
          key={formKey}
          userId={userId}
          onAuthExpired={expireSession}
          onScheduled={(notification) => {
            setNotifications((previous) => upsertById(previous, notification));
          }}
        />

        <div className="activity">
          <h2 className="activity__heading">Actividad</h2>
          <FilterBar
            filters={filters}
            onFilterChange={setFilters}
            visibleCount={visible.length}
            onClearAll={() => setFilters(EMPTY_FILTERS)}
          />
          {filterError && <p role="alert" className="error">{filterError}</p>}

          {listError && notifications.length > 0 && (
            <InlineNotice kind="error">{LIST_ERROR_HEADING}</InlineNotice>
          )}
          {refreshing && hasLoaded && (
            <span className="sr-only" role="status">
              Actualizando…
            </span>
          )}

          <NotificationList
            notifications={visible}
            loading={!hasLoaded}
            error={notifications.length > 0 ? null : listError}
            filtersActive={filtersActive}
            onRetry={() => load(currentUser.current)}
            onClearFilters={() => setFilters(EMPTY_FILTERS)}
            onSchedule={() => document.getElementById('schedule-title')?.focus()}
            onCancel={handleCancel}
            rowStates={rowStates}
            highlightedIds={highlights}
          />
        </div>
      </div>

      {cancelTarget && (
        <ConfirmDialog
          open
          title="¿Cancelar esta notificación?"
          description={`Se cancelará “${cancelTarget.title}”. Esta acción no se puede deshacer.`}
          onConfirm={() => handleConfirmCancel(cancelTarget)}
          onCancel={() => setCancelTarget(null)}
          busy={rowStates[cancelTarget.id]?.busy}
        />
      )}
    </main>
  );
}
