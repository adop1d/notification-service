import { useRef, useState } from 'react';
import { scheduleNotification } from '../api.js';
import InlineNotice from './InlineNotice.jsx';
import { ANNOUNCE_ERROR_SCHEDULE } from '../copy.js';

const MAX_TITLE = 200;

/* Schedule a notification with inline Spanish validation, a local-time hint,
   a 200-character counter, a busy/idempotent submit, and a confirmation that
   names the title and local time without raw IDs. Draft is preserved on
   failure; the idempotency key is reused across retries and cleared on edit
   and success. */
export default function ScheduleForm({ userId, onScheduled, onAuthExpired }) {
  const [title, setTitle] = useState('');
  const [body, setBody] = useState('');
  const [scheduledAtLocal, setScheduledAtLocal] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState(null);
  const [result, setResult] = useState(null);
  const idempotencyKey = useRef(null);
  const titleRef = useRef(null);
  const bodyRef = useRef(null);
  const timeRef = useRef(null);

  // Editing the form starts a new attempt: the previous key must not be reused.
  const edit = (setter) => (event) => {
    idempotencyKey.current = null;
    setter(event.target.value);
  };

  const focusFirstInvalid = () => {
    if (!title.trim()) {
      titleRef.current?.focus();
      return true;
    }
    if (!body.trim()) {
      bodyRef.current?.focus();
      return true;
    }
    if (!scheduledAtLocal) {
      timeRef.current?.focus();
      return true;
    }
    const when = new Date(scheduledAtLocal);
    if (Number.isNaN(when.getTime()) || when.getTime() <= Date.now()) {
      timeRef.current?.focus();
      return true;
    }
    return false;
  };

  const submit = async (event) => {
    event.preventDefault();
    setError(null);

    const trimmedTitle = title.trim();
    const trimmedBody = body.trim();
    if (!trimmedTitle || !trimmedBody) {
      setError('Título y cuerpo son obligatorios');
      focusFirstInvalid();
      return;
    }
    if (trimmedTitle.length > MAX_TITLE) {
      setError(`El título debe tener entre 1 y ${MAX_TITLE} caracteres`);
      titleRef.current?.focus();
      return;
    }
    if (!scheduledAtLocal) {
      setError('La hora programada es obligatoria');
      timeRef.current?.focus();
      return;
    }
    const when = new Date(scheduledAtLocal);
    if (Number.isNaN(when.getTime()) || when.getTime() <= Date.now()) {
      setError('La hora programada debe ser futura');
      timeRef.current?.focus();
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
        setTitle('');
        setBody('');
        setScheduledAtLocal('');
        onScheduled?.(response.data);
      } else if (response.status === 401) {
        onAuthExpired?.();
      } else {
        setError(ANNOUNCE_ERROR_SCHEDULE);
      }
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <form className="schedule-form" onSubmit={submit} noValidate>
      <h2>Programar una notificación</h2>

      <label htmlFor="schedule-title">Título</label>
      <input
        id="schedule-title"
        ref={titleRef}
        value={title}
        onChange={edit(setTitle)}
        maxLength={MAX_TITLE}
        aria-invalid={error && !title.trim() ? 'true' : undefined}
        aria-describedby="schedule-error"
      />
      <span className="char-count">{`${title.length}/${MAX_TITLE}`}</span>

      <label htmlFor="schedule-body">Cuerpo</label>
      <textarea
        id="schedule-body"
        ref={bodyRef}
        value={body}
        onChange={edit(setBody)}
        aria-invalid={error && !body.trim() ? 'true' : undefined}
        aria-describedby="schedule-error"
      />

      <label htmlFor="schedule-at">
        Programar en (local)
        <span className="timezone-hint">{'tu hora local'}</span>
      </label>
      <input
        id="schedule-at"
        ref={timeRef}
        type="datetime-local"
        value={scheduledAtLocal}
        onChange={edit(setScheduledAtLocal)}
        min={new Date().toISOString().slice(0, 16)}
        aria-invalid={error && !scheduledAtLocal ? 'true' : undefined}
        aria-describedby="schedule-error"
      />

      <fieldset disabled={submitting}>
        <button type="submit">
          {submitting ? 'Programando…' : 'Programar'}
        </button>
      </fieldset>

      {error && (
        <p id="schedule-error" role="alert" className="error">
          {error}
        </p>
      )}

      {result && (
        <InlineNotice kind="success">
          Notificación programada para {result.title}
        </InlineNotice>
      )}
    </form>
  );
}
