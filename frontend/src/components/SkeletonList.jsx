import { useLocale } from '../i18n.jsx';

/* Stable ledger skeleton: 3 placeholder rows matching the final geometry so
   the layout does not shift when data arrives. */
export default function SkeletonList() {
  const { copy } = useLocale();
  return (
    <section
      className="skeleton-list"
      aria-busy="true"
      aria-label={copy.ACTIVITY_HEADING}
    >
      <span className="sr-only">{copy.LOADING_NOTIFICATIONS}</span>
      <ul className="skeleton-list__rows">
        {[0, 1, 2].map((key) => (
          <li key={key} className="skeleton-row" aria-hidden="true">
            <span className="skeleton-row__time" />
            <span className="skeleton-row__main">
              <span className="skeleton-row__title" />
              <span className="skeleton-row__meta" />
            </span>
            <span className="skeleton-row__status" />
          </li>
        ))}
      </ul>
    </section>
  );
}
