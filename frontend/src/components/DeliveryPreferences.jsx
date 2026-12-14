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
  availableChannels = [],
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

  const errorMessage = (response) => {
    if (response.errorCode === 'channel_not_active') return copy.DELIVERY_CHANNEL_NOT_ACTIVE;
    if (response.errorCode === 'unsupported') return copy.DELIVERY_PUSH_UNSUPPORTED;
    if (response.errorCode === 'denied') return copy.DELIVERY_PUSH_DENIED;
    return copy.DELIVERY_ERROR;
  };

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
        setError(errorMessage(response));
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

  const togglePush = () => {
    if (active('webpush')) {
      run('webpush', () => deleteWebPushToken(userId));
      return;
    }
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
  };

  const emailDestination = active('email');
  const pushDestination = active('webpush');
  const emailAvailable = availableChannels.includes('email') && Boolean(email) && emailVerified;
  const pushAvailable = availableChannels.includes('webpush') && Boolean(fcm);
  const rows = [];

  if (emailDestination || emailAvailable) {
    rows.push({
      channel: 'email',
      destination: emailDestination,
      label: copy.CHANNEL_EMAIL,
      meta: emailDestination?.displayHint || email,
      enable: copy.DELIVERY_EMAIL_ENABLE,
      disable: copy.DELIVERY_EMAIL_DISABLE,
      toggle: toggleEmail,
    });
  }
  if (pushDestination || pushAvailable) {
    rows.push({
      channel: 'webpush',
      destination: pushDestination,
      label: copy.CHANNEL_WEBPUSH,
      meta: pushDestination?.displayHint || copy.DELIVERY_NONE,
      enable: copy.DELIVERY_PUSH_ENABLE,
      disable: copy.DELIVERY_PUSH_DISABLE,
      toggle: togglePush,
    });
  }

  if (rows.length === 0) return null;

  return (
    <section className="delivery-preferences" aria-labelledby="delivery-preferences-heading">
      <div className="delivery-preferences__head">
        <h3 id="delivery-preferences-heading">{copy.DELIVERY_PREFERENCES_HEADING}</h3>
        <p className="delivery-preferences__intro">{copy.DELIVERY_PREFERENCES_INTRO}</p>
      </div>

      {rows.map((row) => (
        <div className="delivery-preferences__row" key={row.channel}>
          <div className="delivery-preferences__meta">
            <span className="delivery-preferences__channel">{row.label}</span>
            <span className="delivery-preferences__status">
              {row.destination
                ? `${copy.DELIVERY_ACTIVE_DESTINATION}: ${row.meta}`
                : row.meta}
            </span>
          </div>
          <button
            type="button"
            className="delivery-preferences__action"
            onClick={row.toggle}
            disabled={busy !== null}
          >
            {busy === row.channel
              ? copy.DELIVERY_UPDATING
              : row.destination
                ? row.disable
                : row.enable}
          </button>
        </div>
      ))}

      {error && (
        <p role="alert" className="error">
          {error}
        </p>
      )}
    </section>
  );
}
