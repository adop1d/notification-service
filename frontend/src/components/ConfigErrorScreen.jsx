import { useLocale } from '../i18n.jsx';

/* Blocking runtime-configuration failure. No dashboard shell and no guessed
   endpoints; the raw validation message is operator detail only. */
export default function ConfigErrorScreen({ error }) {
  const { copy } = useLocale();
  return (
    <main className="config-error">
      <span className="wordmark">{copy.APP_NAME}</span>
      <div role="alert">
        <h1>{copy.CONFIG_ERROR_HEADING}</h1>
        <p>{copy.CONFIG_ERROR_BODY}</p>
      </div>
      <details className="config-error__details">
        <summary>{copy.CONFIG_ERROR_DETAILS_LABEL}</summary>
        <p>{error}</p>
      </details>
    </main>
  );
}
