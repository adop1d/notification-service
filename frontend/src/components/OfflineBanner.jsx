import { utilityIcon } from './icons.jsx';
import { OFFLINE_BANNER, OFFLINE_RECONNECTING, OFFLINE_RETRY } from '../copy.js';

/* Offline surface: the list stays readable; reconnection is automatic and the
   manual retry is explicit. Reconnecting uses the same banner in place. */
export default function OfflineBanner({ onRetry, reconnecting = false }) {
  return (
    <div className="offline-banner" role="status">
      {utilityIcon(reconnecting ? 'refresh' : 'wifi-off', 20)}
      <p>{reconnecting ? OFFLINE_RECONNECTING : OFFLINE_BANNER}</p>
      <button type="button" onClick={onRetry}>
        {OFFLINE_RETRY}
      </button>
    </div>
  );
}
