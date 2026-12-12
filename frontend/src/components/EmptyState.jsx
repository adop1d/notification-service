import { utilityIcon } from './icons.jsx';
import { useLocale } from '../i18n.jsx';

/* Empty account and filtered-empty surfaces. Not a failure, so no live role.
   The unfiltered CTA moves focus to the scheduling form; the filtered CTA
   clears the filters. */
export default function EmptyState({ filtered = false, onAction }) {
  const { copy } = useLocale();
  return (
    <div className="state state--empty">
      {utilityIcon(filtered ? 'filter' : 'inbox', 24)}
      <h2>{filtered ? copy.FILTERED_EMPTY_HEADING : copy.EMPTY_STATE_HEADING}</h2>
      <p>{filtered ? copy.FILTERED_EMPTY_BODY : copy.EMPTY_STATE_BODY}</p>
      <button type="button" onClick={onAction}>
        {filtered ? copy.FILTERED_EMPTY_CTA : copy.EMPTY_STATE_CTA}
      </button>
    </div>
  );
}
