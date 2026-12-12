export const STATUSES = ['all', 'scheduled', 'sending', 'delivered', 'failed', 'undelivered', 'cancelled'];

const toMillis = (value) => {
  if (value === null || value === undefined || value === '') return null;
  const ms = new Date(value).getTime();
  return Number.isNaN(ms) ? null : ms;
};

/** Returns a validation message when the date range is inverted, else null. Message in Spanish. */
export function rangeError(filters) {
  const from = toMillis(filters?.from);
  const to = toMillis(filters?.to);
  return from !== null && to !== null && from > to
    ? 'La fecha "Desde" debe ser anterior a la fecha "Hasta"'
    : null;
}

export function isFiltering(filters) {
  return Boolean(
    filters &&
      ((filters.status && filters.status !== 'all') || filters.from || filters.to),
  );
}

/** Status and inclusive scheduledAt date-range filtering, applied client-side. */
export function applyFilters(notifications, filters) {
  const status = filters?.status || 'all';
  const from = toMillis(filters?.from);
  const to = toMillis(filters?.to);
  const useDates = !(from !== null && to !== null && from > to);

  return (notifications || []).filter((n) => {
    if (status !== 'all' && n.status !== status) return false;
    if (!useDates) return true;
    const at = new Date(n.scheduledAt).getTime();
    if (from !== null && at < from) return false;
    if (to !== null && at > to) return false;
    return true;
  });
}

/** Insert or replace a notification by id so duplicates never add a second row. */
export function upsertById(list, item) {
  const index = list.findIndex((n) => n.id === item.id);
  if (index === -1) return [...list, item];
  const next = list.slice();
  next[index] = { ...next[index], ...item };
  return next;
}
