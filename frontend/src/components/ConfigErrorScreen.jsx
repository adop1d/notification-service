import {
  APP_NAME,
  CONFIG_ERROR_HEADING,
  CONFIG_ERROR_BODY,
  CONFIG_ERROR_DETAILS_LABEL,
} from '../copy.js';

/* Blocking runtime-configuration failure. No dashboard shell and no guessed
   endpoints; the raw validation message is operator detail only. */
export default function ConfigErrorScreen({ error }) {
  return (
    <main className="config-error">
      <span className="wordmark">{APP_NAME}</span>
      <div role="alert">
        <h1>{CONFIG_ERROR_HEADING}</h1>
        <p>{CONFIG_ERROR_BODY}</p>
      </div>
      <details className="config-error__details">
        <summary>{CONFIG_ERROR_DETAILS_LABEL}</summary>
        <p>{error}</p>
      </details>
    </main>
  );
}
