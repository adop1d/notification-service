import { utilityIcon } from './icons.jsx';
import { useLocale } from '../i18n.jsx';

/* Blocking list-load failure. role="alert" wraps the user-facing message only;
   the raw server detail stays behind the technical disclosure. */
export default function ErrorState({ error, onRetry }) {
  const { copy } = useLocale();
  return (
    <div className="state state--error">
      {utilityIcon('alert-circle', 24)}
      <div role="alert">
        <h2>{copy.LIST_ERROR_HEADING}</h2>
        <p>{copy.LIST_ERROR_BODY}</p>
      </div>
      <button type="button" onClick={onRetry}>
        {copy.ACTION_RETRY}
      </button>
      {error && (
        <details className="state__details">
          <summary>{copy.DETAILS_LABEL}</summary>
          <p>{error}</p>
        </details>
      )}
    </div>
  );
}
