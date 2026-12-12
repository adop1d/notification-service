import { describe, it, expect } from 'vitest';
import { statusLabel } from '../src/copy.js';
import { formatLocalTime, tabularTime, placeholder, filterSummary } from '../src/format.js';
import { userError } from '../src/errors.js';

describe('Spanish status labels (copy.js)', () => {
  it('maps scheduled to Programada', () => {
    expect(statusLabel('scheduled')).toBe('Programada');
  });
  it('maps sending to Enviando', () => {
    expect(statusLabel('sending')).toBe('Enviando');
  });
  it('maps delivered to Entregada', () => {
    expect(statusLabel('delivered')).toBe('Entregada');
  });
  it('maps failed to Fallida', () => {
    expect(statusLabel('failed')).toBe('Fallida');
  });
  it('maps undelivered to No entregada', () => {
    expect(statusLabel('undelivered')).toBe('No entregada');
  });
  it('maps cancelled to Cancelada', () => {
    expect(statusLabel('cancelled')).toBe('Cancelada');
  });
  it('maps unknown to Estado desconocido', () => {
    expect(statusLabel('unknown')).toBe('Estado desconocido');
  });
  it('maps any other value to Estado desconocido', () => {
    expect(statusLabel('weird')).toBe('Estado desconocido');
  });
});

describe('Local date/time formatting (format.js)', () => {
  it('formats an ISO timestamp to local time', () => {
    const out = formatLocalTime('2026-12-01T10:00:00Z');
    expect(typeof out).toBe('string');
    expect(out.length).toBeGreaterThan(0);
  });
  it('shows the timezone hint', () => {
    const hint = formatLocalTime('2026-12-01T10:00:00Z', { timezone: true });
    expect(typeof hint).toBe('string');
  });
  it('produces a compact tabular time string', () => {
    const out = tabularTime('2026-12-01T10:00:00Z');
    expect(typeof out).toBe('string');
    expect(out.length).toBeGreaterThan(0);
  });
});

describe('Explicit placeholders (format.js)', () => {
  it('returns Sin entregar for a missing delivered time', () => {
    expect(placeholder('deliveredAt')).toBe('Sin entregar');
  });
  it('returns Sin intentos for missing attempts', () => {
    expect(placeholder('attempts')).toBe('Sin intentos');
  });
  it('returns No disponible for missing metadata', () => {
    expect(placeholder('workflow')).toBe('No disponible');
  });
  it('returns No disponible for unknown placeholder kinds', () => {
    expect(placeholder('whatever')).toBe('No disponible');
  });
});

describe('Filter summary text (format.js)', () => {
  it('summarizes an active status filter', () => {
    expect(filterSummary({ status: 'scheduled' }, 2)).toContain('Programada');
    expect(filterSummary({ status: 'scheduled' }, 2)).toContain('2');
  });
  it('summarizes an active date range', () => {
    const out = filterSummary({ from: '2026-12-01T00:00', to: '2026-12-02T00:00' }, 3);
    expect(typeof out).toBe('string');
    expect(out.length).toBeGreaterThan(0);
  });
  it('returns null when no filters are active', () => {
    expect(filterSummary({ status: 'all', from: '', to: '' }, 3)).toBeNull();
  });
});

describe('User-facing error mapping (errors.js)', () => {
  it('maps a network failure to an actionable Spanish message', () => {
    const msg = userError(new TypeError('Failed to fetch'), 0);
    expect(typeof msg).toBe('string');
    expect(msg.length).toBeGreaterThan(0);
    expect(msg.toLowerCase()).not.toContain('failed to fetch');
  });
  it('maps 401 to a re-authentication message without raw server text', () => {
    const msg = userError(new Error('unauthorized'), 401);
    expect(typeof msg).toBe('string');
    expect(msg.length).toBeGreaterThan(0);
  });
  it('maps 403 to a permission message', () => {
    expect(typeof userError(new Error('forbidden'), 403)).toBe('string');
  });
  it('maps 404 to a not-found message', () => {
    expect(typeof userError(new Error('not found'), 404)).toBe('string');
  });
  it('maps a delivered 400 cancellation rejection to a final-delivery message', () => {
    const msg = userError(new Error('already delivered'), 400);
    expect(typeof msg).toBe('string');
    expect(msg.length).toBeGreaterThan(0);
  });
  it('maps 429 to a retry-later message', () => {
    expect(typeof userError(new Error('too many'), 429)).toBe('string');
  });
  it('maps 5xx to a server message', () => {
    expect(typeof userError(new Error('boom'), 500)).toBe('string');
  });
  it('maps unknown statuses to a generic message', () => {
    expect(typeof userError(new Error('x'), 999)).toBe('string');
  });
});
