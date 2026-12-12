import { useLocale } from '../i18n.jsx';

/* Explicit two-option language control: both languages stay visible and the
   active one is exposed with aria-pressed. */
export default function LanguageSwitcher() {
  const { locale, setLocale, copy } = useLocale();

  return (
    <div
      className="language-switch"
      role="group"
      aria-label={copy.LANGUAGE_LABEL}
    >
      <button
        type="button"
        className="language-switch__option"
        aria-pressed={locale === 'es'}
        aria-label={copy.LANG_ES}
        onClick={() => setLocale('es')}
      >
        {copy.LANG_ES_SHORT}
      </button>
      <button
        type="button"
        className="language-switch__option"
        aria-pressed={locale === 'en'}
        aria-label={copy.LANG_EN}
        onClick={() => setLocale('en')}
      >
        {copy.LANG_EN_SHORT}
      </button>
    </div>
  );
}
