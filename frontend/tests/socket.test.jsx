import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { render, act, screen } from '@testing-library/react';
import { useNotificationSocket } from '../src/useNotificationSocket.js';

class FakeWebSocket {
  static instances = [];

  constructor(url) {
    this.url = url;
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

function Harness({ userId, onMessage, onOpen }) {
  const state = useNotificationSocket(userId, onMessage, onOpen);
  return <div data-testid="state">{state}</div>;
}

describe('useNotificationSocket', () => {
  beforeEach(() => {
    vi.useFakeTimers();
    FakeWebSocket.instances = [];
    global.WebSocket = FakeWebSocket;
  });

  afterEach(() => {
    vi.useRealTimers();
  });

  it('reports connecting then connected and calls onOpen on every open', () => {
    const onOpen = vi.fn();
    render(<Harness userId="alice" onMessage={vi.fn()} onOpen={onOpen} />);

    expect(screen.getByTestId('state')).toHaveTextContent('connecting');
    expect(FakeWebSocket.instances).toHaveLength(1);
    expect(FakeWebSocket.instances[0].url).toContain('/ws/notifications?userId=alice');

    act(() => FakeWebSocket.instances[0].open());
    expect(screen.getByTestId('state')).toHaveTextContent('connected');
    expect(onOpen).toHaveBeenCalledTimes(1);
  });

  it('parses delivery messages', () => {
    const onMessage = vi.fn();
    render(<Harness userId="alice" onMessage={onMessage} onOpen={vi.fn()} />);
    act(() => FakeWebSocket.instances[0].open());
    act(() => FakeWebSocket.instances[0].message({ id: 'n1', status: 'delivered' }));
    expect(onMessage).toHaveBeenCalledWith({ id: 'n1', status: 'delivered' });
  });

  it('reconnects after a fixed 2 seconds', () => {
    const onOpen = vi.fn();
    render(<Harness userId="alice" onMessage={vi.fn()} onOpen={onOpen} />);
    act(() => FakeWebSocket.instances[0].open());

    act(() => FakeWebSocket.instances[0].emitClose());
    expect(screen.getByTestId('state')).toHaveTextContent('reconnecting');

    act(() => vi.advanceTimersByTime(1999));
    expect(FakeWebSocket.instances).toHaveLength(1);
    act(() => vi.advanceTimersByTime(1));
    expect(FakeWebSocket.instances).toHaveLength(2);

    act(() => FakeWebSocket.instances[1].open());
    expect(screen.getByTestId('state')).toHaveTextContent('connected');
    expect(onOpen).toHaveBeenCalledTimes(2);
  });

  it('closes the old socket on userId change and ignores its messages', () => {
    const onMessage = vi.fn();
    const { rerender } = render(
      <Harness userId="alice" onMessage={onMessage} onOpen={vi.fn()} />,
    );
    const oldSocket = FakeWebSocket.instances[0];
    act(() => oldSocket.open());

    rerender(<Harness userId="bob" onMessage={onMessage} onOpen={vi.fn()} />);

    expect(oldSocket.readyState).toBe(3);
    expect(FakeWebSocket.instances).toHaveLength(2);
    expect(FakeWebSocket.instances[1].url).toContain('userId=bob');

    act(() => oldSocket.message({ id: 'old' }));
    expect(onMessage).not.toHaveBeenCalled();
  });

  it('does not connect without a userId', () => {
    render(<Harness userId="" onMessage={vi.fn()} onOpen={vi.fn()} />);
    expect(screen.getByTestId('state')).toHaveTextContent('idle');
    expect(FakeWebSocket.instances).toHaveLength(0);
  });
});
