import { useRef, useState } from 'react';
import { scheduleNotification } from '../api.js';

export default function ScheduleForm({ userId, onScheduled }) {
  const [title, setTitle] = useState('');
  const [body, setBody] = useState('');
  const [scheduledAtLocal, setScheduledAtLocal] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState(null);
  const [result, setResult] = useState(null);
  const idempotencyKey = useRef(null);

  // Editing the form starts a new attempt: the previous key must not be reused.
  const edit = (setter) => (event) => {
    idempotencyKey.current = null;
    setter(event.target.value);
  };

  const submit = async (event) => {
    event.preventDefault();
    setError(null);

    const trimmedTitle = title.trim();
    const trimmedBody = body.trim();
    if (!trimmedTitle || !trimmedBody) {
      setError('Title and body are required');
      return;
    }
    if (trimmedTitle.length > 200) {
      setError('Title must be 1-200 characters');
      return;
    }
    if (!scheduledAtLocal) {
      setError('A scheduled time is required');
      return;
    }
    const when = new Date(scheduledAtLocal);
    if (Number.isNaN(when.getTime()) || when.getTime() <= Date.now()) {
      setError('The scheduled time must be in the future');
      return;
    }

    if (!idempotencyKey.current) {
      idempotencyKey.current = crypto.randomUUID();
    }
    const key = idempotencyKey.current;

    setSubmitting(true);
    try {
      const response = await scheduleNotification(
        {
          userId,
          title: trimmedTitle,
          body: trimmedBody,
          scheduledAt: when.toISOString(),
          channel: 'websocket',
        },
        key,
      );
      if (response.ok) {
        idempotencyKey.current = null;
        setResult(response.data);
        onScheduled?.(response.data);
      } else {
        setError(response.error || 'Scheduling failed');
      }
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <form className="schedule-form" onSubmit={submit}>
      <h2>Schedule a notification</h2>
      <label htmlFor="schedule-title">Title</label>
      <input id="schedule-title" value={title} onChange={edit(setTitle)} />

      <label htmlFor="schedule-body">Body</label>
      <textarea id="schedule-body" value={body} onChange={edit(setBody)} />

      <label htmlFor="schedule-at">Scheduled at (local)</label>
      <input
        id="schedule-at"
        type="datetime-local"
        value={scheduledAtLocal}
        onChange={edit(setScheduledAtLocal)}
      />

      <button type="submit" disabled={submitting}>
        {submitting ? 'Scheduling…' : 'Schedule'}
      </button>

      {error && <p role="alert" className="error">{error}</p>}
      {result && (
        <p className="notice">
          Scheduled {result.id} — status {result.status}
          {result.temporalWorkflowId ? ` — workflow ${result.temporalWorkflowId}` : ''}
        </p>
      )}
    </form>
  );
}
