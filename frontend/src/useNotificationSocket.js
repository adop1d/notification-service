import { useEffect, useRef, useState } from 'react';

const RETRY_MS = 2000;

let socketBaseUrl = '';
let tokenProvider = null;

export function configureSocket({ wsBaseUrl = '', getToken = null }) {
  const url = new URL(wsBaseUrl);
  if (url.protocol === 'https:') url.protocol = 'wss:';
  if (url.protocol === 'http:') url.protocol = 'ws:';
  socketBaseUrl = url.toString().replace(/\/$/, '');
  tokenProvider = getToken;
}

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

    const connect = async () => {
      if (stopped) return;
      setState(hasConnected ? 'reconnecting' : 'connecting');

      let token = null;
      try {
        token = tokenProvider ? await tokenProvider() : null;
      } catch {
        if (stopped) return;
        retryTimer = setTimeout(connect, RETRY_MS);
        return;
      }
      if (stopped) return;

      const url = `${socketBaseUrl}/ws/notifications?userId=${encodeURIComponent(userId)}`;
      socket = token ? new WebSocket(url, ['bearer', token]) : new WebSocket(url);

      socket.onopen = () => {
        if (stopped) return;
        hasConnected = true;
        setState('connected');
        onOpenRef.current?.();
      };
      socket.onmessage = (event) => {
        if (stopped) return;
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
