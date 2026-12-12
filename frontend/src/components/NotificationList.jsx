import NotificationItem from './NotificationItem.jsx';
import SkeletonList from './SkeletonList.jsx';
import EmptyState from './EmptyState.jsx';
import ErrorState from './ErrorState.jsx';
import { useLocale } from '../i18n.jsx';

/* Semantic activity ledger: hairline-separated items, title-first,
   chronological. Loading, empty, filtered-empty, and error states replace
   the list body only; the section heading and filter bar stay stable. */
export default function NotificationList({
  notifications,
  loading,
  error,
  filtersActive,
  onRetry,
  onClearFilters,
  onSchedule,
  onCancel,
  rowStates = {},
  highlightedIds = {},
}) {
  const { copy } = useLocale();
  if (loading) return <SkeletonList />;
  if (error) return <ErrorState error={error} onRetry={onRetry} />;

  if (!notifications || notifications.length === 0) {
    return filtersActive ? (
      <EmptyState filtered onAction={onClearFilters} />
    ) : (
      <EmptyState onAction={onSchedule} />
    );
  }

  return (
    <section className="notification-ledger" aria-label={copy.ACTIVITY_HEADING}>
      <ul className="notification-ledger__list">
        {notifications.map((notification) => (
          <li key={notification.id} className="notification-ledger__item">
            <NotificationItem
              notification={notification}
              rowState={rowStates[notification.id]}
              highlighted={Boolean(highlightedIds[notification.id])}
              onCancel={onCancel}
            />
          </li>
        ))}
      </ul>
    </section>
  );
}
