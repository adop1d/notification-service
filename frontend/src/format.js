/* Local date/time formatting, timezone hints, explicit placeholders, and
   active-filter summaries. Uses the browser's local time zone; shows the
   timezone name when Intl can resolve it. Defaults to Spanish so callers that
   do not pass a locale keep the Spanish-first behaviour. */

import { CATALOGUES, DEFAULT_LOCALE } from './copy.js';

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
export function formatLocalTime(
  iso,
  { timezone = false, locale = DEFAULT_LOCALE } = {},
) {
  if (!iso) return '';
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return '';
  const base = date.toLocaleString(locale, options);
  if (!timezone) return base;
  try {
    const tz = Intl.DateTimeFormat().resolvedOptions().timeZone;
    return `${base} (${tz})`;
  } catch {
    return base;
  }
}

/** Compact tabular time string for ledger metadata. */
export function tabularTime(iso, locale = DEFAULT_LOCALE) {
  if (!iso) return '';
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return '';
  return date.toLocaleTimeString(locale, {
    hour: '2-digit',
    minute: '2-digit',
  });
}

/** Tabular date string for ledger metadata. */
export function tabularDate(iso, locale = DEFAULT_LOCALE) {
  if (!iso) return '';
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return '';
  return date.toLocaleDateString(locale, dateOptions);
}

/** Explicit placeholders for missing metadata, in the active language. */
export function placeholder(kind, copy = CATALOGUES[DEFAULT_LOCALE]) {
  return copy.placeholder(kind);
}

/** Human-readable summary of active filters, or null when none are active. */
export function filterSummary(
  filters,
  visibleCount,
  copy = CATALOGUES[DEFAULT_LOCALE],
  locale = DEFAULT_LOCALE,
) {
  if (filters.status === 'all' && !filters.from && !filters.to) {
    return null;
  }

  const parts = [];
  if (filters.status && filters.status !== 'all') {
    parts.push(copy.statusLabel(filters.status));
  }
  if (filters.from) {
    parts.push(copy.fromDate(tabularDate(filters.from, locale)));
  }
  if (filters.to) {
    parts.push(copy.toDate(tabularDate(filters.to, locale)));
  }
  parts.push(copy.resultCount(visibleCount));
  return parts.join(' · ');
}
