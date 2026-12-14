import { useEffect, useRef, useState } from 'react';
import { sileo, Toaster } from 'sileo';
import 'sileo/styles.css';
import {
  configureApi,
  listNotifications,
  getNotification,
  cancelNotification,
  getDeliveryDestinations,
} from './api.js';
import { applyFilters, rangeError, isFiltering, upsertById } from './filters.js';
import { configureSocket, useNotificationSocket } from './useNotificationSocket.js';
import { useAuth } from './auth/AuthProvider.jsx';
import FilterBar from './components/FilterBar.jsx';
import ConfirmDialog from './components/ConfirmDialog.jsx';
import ScheduleForm from './components/ScheduleForm.jsx';
import DeliveryPreferences from './components/DeliveryPreferences.jsx';
import NotificationList from './components/NotificationList.jsx';
import Pagination from './components/Pagination.jsx';
import ConnectionBadge from './components/ConnectionBadge.jsx';
import AppHeader from './components/AppHeader.jsx';
import InlineNotice from './components/InlineNotice.jsx';
import OfflineBanner from './components/OfflineBanner.jsx';
import { useAnnouncements } from './useAnnouncements.js';
import { playDeliveryChime } from './sound.js';
import { LocaleProvider, useLocale } from './i18n.jsx';

const EMPTY_FILTERS = { status: 'all', from: '', to: '' };
const PAGE_SIZE = 8;

function Dashboard({ config }) {
  const runtime = config || {
    apiBaseUrl: 'http://localhost:8080',
    wsBaseUrl: 'ws://localhost:8080',
  };
  const { enabled, sub, user, getToken, signOut } = useAuth();
  const { copy } = useLocale();
  const userId = sub || 'local-user';
  const [notifications, setNotifications] = useState([]);
  const [hasLoaded, setHasLoaded] = useState(false);
  const [refreshing, setRefreshing] = useState(false);
  const [listError, setListError] = useState(null);
  const [filters, setFilters] = useState(EMPTY_FILTERS);
  const [page, setPage] = useState(1);
  const [rowStates, setRowStates] = useState({});
  const [cancelTarget, setCancelTarget] = useState(null);
  const [sessionExpired, setSessionExpired] = useState(false);
  const [formKey, setFormKey] = useState(0);
  const [online, setOnline] = useState(true);
  const [highlights, setHighlights] = useState({});
  const [destinations, setDestinations] = useState([]);
  const [providerChannels, setProviderChannels] = useState([]);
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

  const applyDestinations = (response) => {
    if (!response?.ok) return;
    setDestinations(response.data?.destinations || []);
    setProviderChannels(response.data?.availableChannels || []);
  };

  useEffect(() => {
    currentUser.current = userId;
    loadedRef.current = false;
    setNotifications([]);
    setRowStates({});
    setListError(null);
    setSessionExpired(false);
    setHasLoaded(false);
    setPage(1);
    setDestinations([]);
    setProviderChannels([]);
    load(userId);
    getDeliveryDestinations(userId)?.then(applyDestinations);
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
          const nextHighlights = { ...previous };
          delete nextHighlights[next.id];
          return nextHighlights;
        });
      }, 600);

      if (next.status === 'delivered') {
        announce('polite', copy.ANNOUNCE_DELIVERED(next.title || copy.FALLBACK_NOTIFICATION_TITLE), `${next.id}:delivered`);
        sileo.success({
          title: copy.TOAST_DELIVERED,
          description: next.title || copy.FALLBACK_NOTIFICATION_TITLE,
          duration: 6000,
          fill: '#111111',
        });
        playDeliveryChime();
      } else if (next.status === 'cancelled') {
        announce('polite', copy.ANNOUNCE_CANCELLED(next.title || copy.FALLBACK_NOTIFICATION_TITLE), `${next.id}:cancelled`);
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
        copy.ANNOUNCE_RECONNECTED,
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
      setRowState(notification.id, { notice: copy.CANCEL_ROW_NOTICE });
      setCancelTarget(null);
      // The cancel trigger disappears after success; move focus to the row.
      document.querySelector(`[data-notification-id="${notification.id}"]`)?.focus();
      return;
    }

    if (response.status === 401) {
      expireSession();
      return;
    }

    if (response.status === 400) {
      setRowState(notification.id, { error: copy.ANNOUNCE_ERROR_CANCEL_DELIVERED });
      const fresh = await getNotification(notification.id);
      if (fresh.ok) {
        setNotifications((previous) => upsertById(previous, fresh.data));
      }
      setCancelTarget(null);
      return;
    }

    setRowState(notification.id, { error: copy.ANNOUNCE_ERROR_CANCEL });
    setCancelTarget(null);
  };

  const filterError = rangeError(filters);
  const visible = applyFilters(notifications, filters);
  const filtersActive = isFiltering(filters);
  const pageCount = Math.max(1, Math.ceil(visible.length / PAGE_SIZE));
  const currentPage = Math.min(page, pageCount);
  const pageStart = (currentPage - 1) * PAGE_SIZE;
  const pageRows = visible.slice(pageStart, pageStart + PAGE_SIZE);

  const changeFilters = (next) => {
    setFilters(next);
    setPage(1);
  };

  const changePage = (next) => {
    setPage(next);
    document.querySelector('.notification-ledger')?.scrollIntoView?.({ block: 'start' });
  };

  const availableChannels = [
    'websocket',
    ...new Set(destinations.map((destination) => destination.channel)),
  ];

  return (
    <main id="main-content" className="app" tabIndex={-1}>
      <a
        href="#main-content"
        className="skip-link"
        onClick={(event) => {
          event.preventDefault();
          document.getElementById('main-content')?.focus();
        }}
      >
        {copy.SKIP_LINK}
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
        <h1 className="page-title">{copy.PAGE_TITLE}</h1>
        <p className="page-intro">{copy.PAGE_INTRO}</p>
      </div>

      <div className="live-regions">
        <span aria-live="polite" aria-atomic="true" className="sr-only" id="polite-announcements">
          {politeMessage}
        </span>
        <span aria-live="assertive" aria-atomic="true" className="sr-only" id="assertive-announcements">
          {assertiveMessage}
        </span>
      </div>

      {sessionExpired && <InlineNotice kind="error">{copy.SESSION_EXPIRED}</InlineNotice>}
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
        <div>
          <ScheduleForm
            key={formKey}
            userId={userId}
            channels={availableChannels}
            onAuthExpired={expireSession}
            onScheduled={(notification) => {
              setNotifications((previous) => upsertById(previous, notification));
            }}
            deliveryPreferences={(
              <DeliveryPreferences
                userId={userId}
                email={user?.email || ''}
                emailVerified={Boolean(user?.emailVerified)}
                fcm={runtime.fcm}
                availableChannels={providerChannels}
                onAuthExpired={expireSession}
                onChange={() => {
                  getDeliveryDestinations(userId)?.then(applyDestinations);
                }}
              />
            )}
          />
        </div>

        <div className="activity">
          <h2 className="activity__heading">{copy.ACTIVITY_HEADING}</h2>
          <FilterBar
            filters={filters}
            onFilterChange={changeFilters}
            visibleCount={visible.length}
            onClearAll={() => changeFilters(EMPTY_FILTERS)}
          />
          {filterError && <p role="alert" className="error">{filterError}</p>}

          {listError && notifications.length > 0 && (
            <InlineNotice kind="error">{copy.LIST_ERROR_HEADING}</InlineNotice>
          )}
          {refreshing && hasLoaded && (
            <span className="sr-only" role="status">
              {copy.REFRESHING}
            </span>
          )}

          <NotificationList
            notifications={pageRows}
            loading={!hasLoaded}
            error={notifications.length > 0 ? null : listError}
            filtersActive={filtersActive}
            onRetry={() => load(currentUser.current)}
            onClearFilters={() => changeFilters(EMPTY_FILTERS)}
            onSchedule={() => document.getElementById('schedule-title')?.focus()}
            onCancel={handleCancel}
            rowStates={rowStates}
            highlightedIds={highlights}
          />
          <Pagination
            page={currentPage}
            pageCount={pageCount}
            firstItem={visible.length === 0 ? 0 : pageStart + 1}
            lastItem={Math.min(pageStart + PAGE_SIZE, visible.length)}
            total={visible.length}
            onPageChange={changePage}
          />
        </div>
      </div>

      {cancelTarget && (
        <ConfirmDialog
          open
          title={copy.DIALOG_CANCEL_TITLE}
          description={copy.dialogCancelDescription(cancelTarget)}
          onConfirm={() => handleConfirmCancel(cancelTarget)}
          onCancel={() => setCancelTarget(null)}
          busy={rowStates[cancelTarget.id]?.busy}
        />
      )}
    </main>
  );
}

export default function App({ config }) {
  return (
    <LocaleProvider>
      <Dashboard config={config} />
      <Toaster position="top-center" offset={80} />
    </LocaleProvider>
  );
}
