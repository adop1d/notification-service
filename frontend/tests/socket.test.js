import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { act, waitFor, renderHook } from '@testing-library/react';
import { configureSocket, useNotificationSocket } from '../src/useNotificationSocket.js';

class FakeWebSocket {
  static instances = [];

  constructor(url, protocols) {
    this.url = url;
    this.protocols = protocols;
    this.readyState = 0;
    this.onopen = null;
    this.onmessage = null;
    this.onclose = null;
    FakeWebSocket.instances.push(this);
  }

  open() {
    this.readyState = 1;
    this.onopen?.({});
  }

  message(payload) {
    this.onmessage?.({ data: JSON.stringify(payload) });
  }

  emitClose() {
    this.readyState = 3;
    this.onclose?.({});
  }

  close() {
    this.readyState = 3;
  }
}

describe('useNotificationSocket', () => {
  let getToken;

  beforeEach(() => {
    vi.useFakeTimers();
    FakeWebSocket.instances = [];
    global.WebSocket = FakeWebSocket;
    getToken = vi.fn(async () => 'token-1');
    configureSocket({ wsBaseUrl: 'https://api.notifications-prod.dev', getToken });
  });

  afterEach(() => {
    vi.useRealTimers();
  });

  it('derives wss, uses the absolute URL, and sends the bearer subprotocol', async () => {
    const onOpen = vi.fn();
    const { result } = renderHook(() => useNotificationSocket('alice', vi.fn(), onOpen));

    await waitFor(() => expect(FakeWebSocket.instances).toHaveLength(1));
    const socket = FakeWebSocket.instances[0];
    expect(socket.url).toBe(
      'wss://api.notifications-prod.dev/ws/notifications?userId=alice',
    );
    expect(socket.protocols).toEqual(['bearer', 'token-1']);
    expect(result.current).toBe('connecting');

    act(() => socket.open());
    expect(result.current).toBe('connected');
    expect(onOpen).toHaveBeenCalledTimes(1);
  });

  it('parses delivery messages', async () => {
    const onMessage = vi.fn();
    renderHook(() => useNotificationSocket('alice', onMessage, vi.fn()));
    await waitFor(() => expect(FakeWebSocket.instances).toHaveLength(1));

    act(() => FakeWebSocket.instances[0].open());
    act(() => FakeWebSocket.instances[0].message({ id: 'n1', status: 'delivered' }));
    expect(onMessage).toHaveBeenCalledWith({ id: 'n1', status: 'delivered' });
  });

  it('reconnects with a freshly refreshed token', async () => {
    getToken
      .mockResolvedValueOnce('token-1')
      .mockResolvedValueOnce('token-2');
    const onOpen = vi.fn();
    const { result } = renderHook(() => useNotificationSocket('alice', vi.fn(), onOpen));
    await waitFor(() => expect(FakeWebSocket.instances).toHaveLength(1));

    act(() => FakeWebSocket.instances[0].open());
    act(() => FakeWebSocket.instances[0].emitClose());
    expect(result.current).toBe('reconnecting');

    await act(async () => {
      await vi.advanceTimersByTimeAsync(2000);
    });
    await waitFor(() => expect(FakeWebSocket.instances).toHaveLength(2));
    expect(FakeWebSocket.instances[1].protocols).toEqual(['bearer', 'token-2']);

    act(() => FakeWebSocket.instances[1].open());
    expect(result.current).toBe('connected');
    expect(onOpen).toHaveBeenCalledTimes(2);
  });

  it('closes the old socket on userId change and ignores its messages', async () => {
    const onMessage = vi.fn();
    const { rerender } = renderHook(
      ({ userId }) => useNotificationSocket(userId, onMessage, vi.fn()),
      { initialProps: { userId: 'alice' } },
    );
    await waitFor(() => expect(FakeWebSocket.instances).toHaveLength(1));
    const oldSocket = FakeWebSocket.instances[0];
    act(() => oldSocket.open());

    rerender({ userId: 'bob' });

    await waitFor(() => expect(FakeWebSocket.instances).toHaveLength(2));
    expect(oldSocket.readyState).toBe(3);
    expect(FakeWebSocket.instances[1].url).toContain('userId=bob');

    act(() => oldSocket.message({ id: 'old' }));
    expect(onMessage).not.toHaveBeenCalled();
  });

  it('does not connect without a userId', () => {
    const { result } = renderHook(() => useNotificationSocket('', vi.fn(), vi.fn()));
    expect(result.current).toBe('idle');
    expect(FakeWebSocket.instances).toHaveLength(0);
  });
});
