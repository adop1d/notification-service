import { useCallback, useEffect, useState } from 'react';
import {
  deleteEmailConsent,
  deleteWebPushToken,
  getDeliveryDestinations,
  putEmailConsent,
  putWebPushToken,
} from '../api.js';
import { enablePush } from '../push.js';
import { useLocale } from '../i18n.jsx';

/* Opt-in registry for external channels. The email address always comes from
   the verified token; the user never types a free-form recipient here. */
export default function DeliveryPreferences({
  userId,
  email,
  emailVerified,
  fcm,
  onAuthExpired,
  onChange,
}) {
  const { copy } = useLocale();
  const [destinations, setDestinations] = useState([]);
  const [busy, setBusy] = useState(null);
  const [error, setError] = useState(null);

  const load = useCallback(async () => {
    const response = (await getDeliveryDestinations(userId)) || { ok: false };
    if (response.status === 401) {
      onAuthExpired?.();
      return;
    }
    if (response.ok) {
      setDestinations(response.data?.destinations || []);
    }
  }, [userId, onAuthExpired]);

  useEffect(() => {
    setDestinations([]);
    setError(null);
    load();
  }, [load]);

  const active = (channel) => destinations.find((row) => row.channel === channel);

  const run = async (channel, action) => {
    setBusy(channel);
    setError(null);
    try {
      const response = await action();
      if (response.status === 401) {
        onAuthExpired?.();
        return;
      }
      if (!response.ok) {
        setError(
          response.errorCode === 'channel_not_active'
            ? copy.DELIVERY_CHANNEL_NOT_ACTIVE
            : copy.DELIVERY_ERROR,
        );
        return;
      }
      await load();
      onChange?.();
    } finally {
      setBusy(null);
    }
  };

  const toggleEmail = () => {
    if (active('email')) {
      run('email', () => deleteEmailConsent(userId));
    } else {
      run('email', () => putEmailConsent(userId, email));
    }
  };

  const togglePush = () =>
    run('webpush', async () => {
      try {
        const token = await enablePush({ fcm });
        return putWebPushToken(userId, token);
      } catch (pushError) {
        return {
          ok: false,
          status: 0,
          errorCode: pushError.code === 'unsupported' ? 'unsupported' : 'denied',
        };
      }
    });

  return (
    <section className="delivery-preferences" aria-labelledby="delivery-preferences-heading">
      <h2 id="delivery-preferences-heading">{copy.DELIVERY_PREFERENCES_HEADING}</h2>
      <p>{copy.DELIVERY_PREFERENCES_INTRO}</p>

      <div className="delivery-preferences__row">
        <div>
          <strong>{copy.CHANNEL_EMAIL}</strong>
          <p>
            {email || copy.DELIVERY_NONE}
            {email && emailVerified ? '' : ` — ${copy.DELIVERY_EMAIL_UNVERIFIED}`}
          </p>
          {active('email') && (
            <p>
              {copy.DELIVERY_ACTIVE_DESTINATION}: {active('email').displayHint}
            </p>
          )}
        </div>
        <button
          type="button"
          onClick={toggleEmail}
          disabled={!emailVerified || !email || busy !== null}
        >
          {busy === 'email'
            ? copy.DELIVERY_UPDATING
            : active('email')
              ? copy.DELIVERY_EMAIL_DISABLE
              : copy.DELIVERY_EMAIL_ENABLE}
        </button>
      </div>

      <div className="delivery-preferences__row">
        <div>
          <strong>{copy.CHANNEL_WEBPUSH}</strong>
          <p>
            {active('webpush')
              ? `${copy.DELIVERY_ACTIVE_DESTINATION}: ${active('webpush').displayHint}`
              : copy.DELIVERY_NONE}
          </p>
        </div>
        <button
          type="button"
          onClick={togglePush}
          disabled={!fcm || busy !== null}
          title={!fcm ? copy.DELIVERY_PUSH_UNSUPPORTED : undefined}
        >
          {busy === 'webpush'
            ? copy.DELIVERY_UPDATING
            : active('webpush')
              ? copy.DELIVERY_PUSH_DISABLE
              : copy.DELIVERY_PUSH_ENABLE}
        </button>
      </div>

      {error && (
        <p role="alert" className="error">
          {error}
        </p>
      )}
    </section>
  );
}
