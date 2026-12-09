import { utilityIcon } from './icons.jsx';
import { LIST_ERROR_HEADING, LIST_ERROR_BODY, ACTION_RETRY } from '../copy.js';

/* Blocking list-load failure. role="alert" wraps the user-facing message only;
   the raw server detail stays behind the technical disclosure. */
export default function ErrorState({ error, onRetry }) {
  return (
    <div className="state state--error">
      {utilityIcon('alert-circle', 24)}
      <div role="alert">
        <h2>{LIST_ERROR_HEADING}</h2>
        <p>{LIST_ERROR_BODY}</p>
      </div>
      <button type="button" onClick={onRetry}>
        {ACTION_RETRY}
      </button>
      {error && (
        <details className="state__details">
          <summary>Detalles técnicos</summary>
          <p>{error}</p>
        </details>
      )}
    </div>
  );
}
