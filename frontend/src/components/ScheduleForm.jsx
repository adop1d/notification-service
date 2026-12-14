import { useEffect, useRef, useState } from 'react';
import { scheduleNotification } from '../api.js';
import InlineNotice from './InlineNotice.jsx';
import { useLocale } from '../i18n.jsx';

const MAX_TITLE = 200;

/* Local wall-clock minute for the datetime input. `toISOString()` would emit UTC
   and block the current local day for users behind UTC. */
function localInputValue(date = new Date()) {
  const pad = (n) => String(n).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}`;
}

/* Schedule a notification with inline Spanish validation, a local-time hint,
   a 200-character counter, a busy/idempotent submit, and a confirmation that
   names the title and local time without raw IDs. Draft is preserved on
   failure; the idempotency key is reused across retries and cleared on edit
   and success. */
export default function ScheduleForm({
  userId,
  onScheduled,
  onAuthExpired,
  channels = ['websocket'],
  deliveryPreferences = null,
}) {
  const { copy } = useLocale();
  const [title, setTitle] = useState('');
  const [body, setBody] = useState('');
  const [scheduledAtLocal, setScheduledAtLocal] = useState('');
  const [channel, setChannel] = useState('websocket');
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState(null);
  const [result, setResult] = useState(null);
  const idempotencyKey = useRef(null);
  const titleRef = useRef(null);
  const bodyRef = useRef(null);
  const timeRef = useRef(null);

  useEffect(() => {
    if (!channels.includes(channel)) setChannel('websocket');
  }, [channels, channel]);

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
      setError(copy.VALIDATION_REQUIRED);
      focusFirstInvalid();
      return;
    }
    if (trimmedTitle.length > MAX_TITLE) {
      setError(copy.validationTitleLength(MAX_TITLE));
      titleRef.current?.focus();
      return;
    }
    if (!scheduledAtLocal) {
      setError(copy.VALIDATION_TIME_REQUIRED);
      timeRef.current?.focus();
      return;
    }
    const when = new Date(scheduledAtLocal);
    if (Number.isNaN(when.getTime()) || when.getTime() <= Date.now()) {
      setError(copy.VALIDATION_TIME_FUTURE);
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
          channel,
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
      } else if (response.errorCode === 'consent_required') {
        setError(copy.DELIVERY_CONSENT_REQUIRED);
      } else if (response.errorCode === 'channel_not_active') {
        setError(copy.DELIVERY_CHANNEL_NOT_ACTIVE);
      } else {
        setError(copy.ANNOUNCE_ERROR_SCHEDULE);
      }
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <form className="schedule-form" onSubmit={submit} noValidate>
      <h2>{copy.SCHEDULE_HEADING}</h2>
      <p className="schedule-live-hint">{copy.SCHEDULE_LIVE_HINT}</p>

      <div className="schedule-form__grid">
        <div className="schedule-form__details">
          <label htmlFor="schedule-title">{copy.SCHEDULE_TITLE_LABEL}</label>
          <input
            id="schedule-title"
            ref={titleRef}
            value={title}
            onChange={edit(setTitle)}
            maxLength={MAX_TITLE}
            aria-invalid={error && !title.trim() ? 'true' : undefined}
            aria-describedby={error ? 'schedule-error' : undefined}
          />
          <span className="char-count">{`${title.length}/${MAX_TITLE}`}</span>

          <label htmlFor="schedule-body">{copy.SCHEDULE_BODY_LABEL}</label>
          <textarea
            id="schedule-body"
            ref={bodyRef}
            value={body}
            onChange={edit(setBody)}
            aria-invalid={error && !body.trim() ? 'true' : undefined}
            aria-describedby={error ? 'schedule-error' : undefined}
          />
        </div>

        <div className="schedule-form__when">
          <label htmlFor="schedule-at">
            {copy.SCHEDULE_AT_LABEL}
            <span className="timezone-hint">{copy.TIMEZONE_HINT}</span>
          </label>
          <input
            id="schedule-at"
            ref={timeRef}
            type="datetime-local"
            value={scheduledAtLocal}
            onChange={edit(setScheduledAtLocal)}
            min={localInputValue()}
            aria-invalid={error && !scheduledAtLocal ? 'true' : undefined}
            aria-describedby={error ? 'schedule-error' : undefined}
          />

          <label htmlFor="schedule-channel">{copy.SCHEDULE_CHANNEL_LABEL}</label>
          <select
            id="schedule-channel"
            value={channel}
            onChange={edit(setChannel)}
          >
            {channels.map((value) => (
              <option key={value} value={value}>
                {copy.channelLabel(value)}
              </option>
            ))}
          </select>

          <fieldset disabled={submitting}>
            <button type="submit">
              {submitting ? copy.SCHEDULE_SUBMITTING : copy.SCHEDULE_SUBMIT}
            </button>
          </fieldset>
        </div>
      </div>

      {deliveryPreferences}

      {error && (
        <p id="schedule-error" role="alert" className="error">
          {error}
        </p>
      )}

      {result && (
        <InlineNotice kind="success">
          {copy.scheduleSuccess(result.title)}
        </InlineNotice>
      )}
    </form>
  );
}
