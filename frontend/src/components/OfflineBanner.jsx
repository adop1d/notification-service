import { utilityIcon } from './icons.jsx';
import { useLocale } from '../i18n.jsx';

/* Offline surface: the list stays readable; reconnection is automatic and the
   manual retry is explicit. Reconnecting uses the same banner in place. */
export default function OfflineBanner({ onRetry, reconnecting = false }) {
  const { copy } = useLocale();
  return (
    <div className="offline-banner" role="status">
      {utilityIcon(reconnecting ? 'refresh' : 'wifi-off', 20)}
      <p>{reconnecting ? copy.OFFLINE_RECONNECTING : copy.OFFLINE_BANNER}</p>
      <button type="button" onClick={onRetry}>
        {copy.OFFLINE_RETRY}
      </button>
    </div>
  );
}
