/* Local date/time formatting, timezone hints, explicit placeholders, and
   active-filter summaries. Uses the browser's local time zone; shows the
   timezone name when Intl can resolve it. */

import { statusLabel } from './copy.js';

const options = {
  weekday: 'short',
  year: 'numeric',
  month: 'short',
  day: 'numeric',
  hour: '2-digit',
  minute: '2-digit',
};

const dateOptions = {
  year: 'numeric',
  month: 'short',
  day: 'numeric',
};

/** Formats an ISO timestamp to a local date/time string. */
export function formatLocalTime(iso, { timezone = false } = {}) {
  if (!iso) return '';
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return '';
  const base = date.toLocaleString(undefined, options);
  if (!timezone) return base;
  try {
    const tz = Intl.DateTimeFormat().resolvedOptions().timeZone;
    return `${base} (${tz})`;
  } catch {
    return base;
  }
}

/** Compact tabular time string for ledger metadata. */
export function tabularTime(iso) {
  if (!iso) return '';
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return '';
  return date.toLocaleTimeString(undefined, {
    hour: '2-digit',
    minute: '2-digit',
  });
}

/** Tabular date string for ledger metadata. */
export function tabularDate(iso) {
  if (!iso) return '';
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return '';
  return date.toLocaleDateString(undefined, dateOptions);
}

/** Explicit placeholders for missing metadata, in Spanish. */
export function placeholder(kind) {
  switch (kind) {
    case 'deliveredAt':
    case 'delivered':
      return 'Sin entregar';
    case 'attempts':
      return 'Sin intentos';
    default:
      return 'No disponible';
  }
}

/** Human-readable summary of active filters, or null when none are active. */
export function filterSummary(filters, visibleCount) {
  if (
    filters.status === 'all' &&
    !filters.from &&
    !filters.to
  ) {
    return null;
  }

  const parts = [];
  if (filters.status && filters.status !== 'all') {
    parts.push(statusLabel(filters.status));
  }
  if (filters.from) {
    parts.push(`desde ${tabularDate(filters.from)}`);
  }
  if (filters.to) {
    parts.push(`hasta ${tabularDate(filters.to)}`);
  }
  parts.push(`${visibleCount} resultado${visibleCount !== 1 ? 's' : ''}`);
  return parts.join(' · ');
}
