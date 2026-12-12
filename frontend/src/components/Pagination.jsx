import { useLocale } from '../i18n.jsx';
import { utilityIcon } from './icons.jsx';

/* Client-side page window for the activity cards. Keeps first, last, and the
   current neighbourhood; gaps collapse to a static ellipsis. */
function pageWindow(current, count) {
  if (count <= 7) {
    return Array.from({ length: count }, (_, index) => index + 1);
  }
  const wanted = new Set([
    1,
    count,
    current - 1,
    current,
    current + 1,
  ]);
  const numbers = [...wanted]
    .filter((page) => page >= 1 && page <= count)
    .sort((a, b) => a - b);

  const slots = [];
  numbers.forEach((page, index) => {
    if (index > 0 && page - numbers[index - 1] > 1) slots.push('ellipsis');
    slots.push(page);
  });
  return slots;
}

export default function Pagination({
  page,
  pageCount,
  firstItem,
  lastItem,
  total,
  onPageChange,
}) {
  const { copy } = useLocale();
  if (pageCount <= 1) return null;

  const go = (next) => {
    if (next < 1 || next > pageCount || next === page) return;
    onPageChange(next);
  };

  return (
    <nav className="pagination" aria-label={copy.PAGINATION_LABEL}>
      <button
        type="button"
        className="pagination__arrow"
        aria-label={copy.PAGINATION_PREV}
        disabled={page === 1}
        onClick={() => go(page - 1)}
      >
        {utilityIcon('caret-left', 16)}
      </button>

      <div className="pagination__pages">
        {pageWindow(page, pageCount).map((entry, index) =>
          entry === 'ellipsis' ? (
            <span key={`gap-${index}`} className="pagination__gap" aria-hidden="true">
              …
            </span>
          ) : (
            <button
              key={entry}
              type="button"
              className="pagination__page"
              aria-label={copy.PAGINATION_PAGE(entry)}
              aria-current={entry === page ? 'page' : undefined}
              onClick={() => go(entry)}
            >
              {entry}
            </button>
          ),
        )}
      </div>

      <button
        type="button"
        className="pagination__arrow"
        aria-label={copy.PAGINATION_NEXT}
        disabled={page === pageCount}
        onClick={() => go(page + 1)}
      >
        {utilityIcon('caret-right', 16)}
      </button>

      <p className="pagination__status" role="status" aria-live="polite">
        {copy.PAGINATION_STATUS(page, pageCount, firstItem, lastItem, total)}
      </p>
    </nav>
  );
}
