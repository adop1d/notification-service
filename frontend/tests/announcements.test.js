import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { renderHook, act } from '@testing-library/react';
import { useAnnouncements } from '../src/useAnnouncements.js';

describe('useAnnouncements (announcements.test.js)', () => {
  beforeEach(() => {
    vi.useFakeTimers();
  });

  afterEach(() => {
    vi.useRealTimers();
  });

  it('announces a polite message once', () => {
    const { result } = renderHook(() => useAnnouncements());
    act(() => {
      result.current.announce('polite', 'Notificación entregada', 'n1:delivered');
    });
    expect(result.current.polite).toContain('Notificación entregada');
  });

  it('announces an assertive message once', () => {
    const { result } = renderHook(() => useAnnouncements());
    act(() => {
      result.current.announce('assertive', 'No se pudo cancelar', 'n1:error');
    });
    expect(result.current.assertive).toContain('No se pudo cancelar');
  });

  it('dedupes by notificationId:status across politeness levels', () => {
    const { result } = renderHook(() => useAnnouncements());
    act(() => {
      result.current.announce('polite', 'Primera', 'n1:delivered');
      result.current.announce('assertive', 'Segunda', 'n1:delivered');
    });
    expect(result.current.polite).toContain('Primera');
    expect(result.current.assertive).not.toContain('Segunda');
  });

  it('suppresses announcements on initial load', () => {
    const { result } = renderHook(() => useAnnouncements({ suppressInitial: true }));
    act(() => {
      result.current.announce('polite', 'Carga inicial', 'initial:n1');
    });
    expect(result.current.polite).not.toContain('Carga inicial');
  });

  it('queues rapid updates in FIFO order, capped at 10 pending', () => {
    const { result } = renderHook(() => useAnnouncements());
    act(() => {
      for (let i = 0; i < 12; i += 1) {
        result.current.announce('polite', `Mensaje ${i}`, `n${i}:delivered`);
      }
    });
    const polite = result.current.polite;
    expect(polite[0]).toBe('Mensaje 2');
    expect(polite[polite.length - 1]).toBe('Mensaje 11');
    expect(polite).toHaveLength(10);
  });
});
