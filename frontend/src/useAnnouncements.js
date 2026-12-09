/* Deduped polite/assertive live-region queue for screen-reader announcements.
   Dedupe key: notificationId:status. FIFO queue capped at 10 pending messages
   so rapid socket frames do not overwrite each other. Never announces the
   initial list load. */

import { useRef, useState } from 'react';

const MAX_PENDING = 10;

export function useAnnouncements({ suppressInitial = false } = {}) {
  const announced = useRef(new Set());
  const initial = useRef(suppressInitial);
  const [polite, setPolite] = useState([]);
  const [assertive, setAssertive] = useState([]);

  function announce(politeness, message, key) {
    if (initial.current) {
      initial.current = false;
      return;
    }
    const dedupeKey = key || `${politeness}:${message}`;
    if (announced.current.has(dedupeKey)) return;
    announced.current.add(dedupeKey);
    const setter = politeness === 'assertive' ? setAssertive : setPolite;
    setter((previous) => [...previous.slice(-(MAX_PENDING - 1)), message]);
  }

  return {
    announce,
    polite,
    assertive,
    politeMessage: polite.at(-1) || '',
    assertiveMessage: assertive.at(-1) || '',
  };
}
