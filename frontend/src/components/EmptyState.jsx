import { utilityIcon } from './icons.jsx';
import {
  EMPTY_STATE_HEADING,
  EMPTY_STATE_BODY,
  EMPTY_STATE_CTA,
  FILTERED_EMPTY_HEADING,
  FILTERED_EMPTY_BODY,
  FILTERED_EMPTY_CTA,
} from '../copy.js';

/* Empty account and filtered-empty surfaces. Not a failure, so no live role.
   The unfiltered CTA moves focus to the scheduling form; the filtered CTA
   clears the filters. */
export default function EmptyState({ filtered = false, onAction }) {
  return (
    <div className="state state--empty">
      {utilityIcon(filtered ? 'filter' : 'inbox', 24)}
      <h2>{filtered ? FILTERED_EMPTY_HEADING : EMPTY_STATE_HEADING}</h2>
      <p>{filtered ? FILTERED_EMPTY_BODY : EMPTY_STATE_BODY}</p>
      <button type="button" onClick={onAction}>
        {filtered ? FILTERED_EMPTY_CTA : EMPTY_STATE_CTA}
      </button>
    </div>
  );
}
