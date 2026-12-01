import { useEffect, useRef, useState } from 'react';

const RETRY_MS = 2000;

/**
 * Opens the notification WebSocket for a userId, retries every 2 seconds after
 * a close, and reloads the list (onOpen) on every successful open so deliveries
 * missed while offline are reconciled.
 */
export function useNotificationSocket(userId, onMessage, onOpen) {
  const [state, setState] = useState('idle');
  const onMessageRef = useRef(onMessage);
  const onOpenRef = useRef(onOpen);
  onMessageRef.current = onMessage;
  onOpenRef.current = onOpen;

  useEffect(() => {
    if (!userId) {
      setState('idle');
      return undefined;
    }

    let socket = null;
    let retryTimer = null;
    let stopped = false;
    let hasConnected = false;

    const connect = () => {
      if (stopped) return;
      setState(hasConnected ? 'reconnecting' : 'connecting');
      const protocol = window.location.protocol === 'https:' ? 'wss:' : 'ws:';
      const url = `${protocol}//${window.location.host}/ws/notifications?userId=${encodeURIComponent(userId)}`;
      socket = new WebSocket(url);

      socket.onopen = () => {
        if (stopped) return;
        hasConnected = true;
        setState('connected');
        onOpenRef.current?.();
      };
      socket.onmessage = (event) => {
        try {
          onMessageRef.current?.(JSON.parse(event.data));
        } catch {
          // Ignore malformed frames; the list reload reconciles state.
        }
      };
      socket.onclose = () => {
        if (stopped) return;
        setState('reconnecting');
        retryTimer = setTimeout(connect, RETRY_MS);
      };
    };

    connect();

    return () => {
      stopped = true;
      clearTimeout(retryTimer);
      if (socket) {
        socket.onopen = null;
        socket.onmessage = null;
        socket.onclose = null;
        socket.close();
      }
    };
  }, [userId]);

  return state;
}
