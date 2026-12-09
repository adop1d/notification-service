import { describe, it, expect } from 'vitest';
import { applyFilters, rangeError, upsertById } from '../src/filters.js';

const rows = [
  { id: '1', status: 'programada', scheduledAt: '2026-12-01T10:00:00Z', title: 'a' },
  { id: '2', status: 'entregada', scheduledAt: '2026-12-01T11:00:00Z', title: 'b' },
  { id: '3', status: 'cancelada', scheduledAt: '2026-12-02T10:00:00Z', title: 'c' },
];

describe('applyFilters — español (filters.test.js)', () => {
  it('filters by Spanish status label', () => {
    expect(applyFilters(rows, { status: 'programada' }).map((r) => r.id)).toEqual(['1']);
  });

  it('applies inclusive from/to bounds', () => {
    const from = new Date('2026-12-01T10:00:00Z');
    const to = new Date('2026-12-01T11:00:00Z');
    const filtered = applyFilters(rows, { status: 'all', from, to });
    expect(filtered.map((r) => r.id)).toEqual(['1', '2']);
  });

  it('does not filter by date when from > to', () => {
    expect(rangeError({ from: '2026-12-02T00:00', to: '2026-12-01T00:00' })).toBeTruthy();
    const filtered = applyFilters(rows, {
      status: 'all',
      from: '2026-12-02T00:00',
      to: '2026-12-01T00:00',
    });
    expect(filtered).toHaveLength(3);
  });

  it('restores the full list when filters are cleared', () => {
    expect(applyFilters(rows, { status: 'all', from: '', to: '' })).toHaveLength(3);
  });

  it('range error message is in Spanish', () => {
    expect(rangeError({ from: '2026-12-02T00:00', to: '2026-12-01T00:00' })).toMatch(
      /desde|hasta/i,
    );
  });

  describe('upsertById', () => {
    it('replaces an existing row instead of adding a duplicate', () => {
      const once = upsertById([], { id: 'x', status: 'programada' });
      const twice = upsertById(once, { id: 'x', status: 'programada' });
      expect(twice).toHaveLength(1);
    });

    it('appends a new row', () => {
      expect(upsertById([{ id: 'a' }], { id: 'b' })).toHaveLength(2);
    });
  });
});
