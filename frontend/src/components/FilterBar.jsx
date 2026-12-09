import { useCallback } from 'react';
import { STATUSES } from '../filters.js';
import { statusLabel } from '../copy.js';

/* Spanish status/from/to filter controls with active-filter summary,
   clear-all, inline range error, and live visible count. */
export default function FilterBar({
  filters,
  onFilterChange,
  visibleCount,
  onClearAll,
}) {
  const filterError = useCallback(() => {
    const from = filters?.from ? new Date(filters.from).getTime() : null;
    const to = filters?.to ? new Date(filters.to).getTime() : null;
    return from !== null && to !== null && from > to
      ? 'La fecha "Desde" debe ser anterior a la fecha "Hasta"'
      : null;
  }, [filters]);

  const activeCount = useCallback(() => {
    return (
      (filters?.status && filters.status !== 'all') ||
      Boolean(filters?.from) ||
      Boolean(filters?.to)
    );
  }, [filters]);

  const handleChange = useCallback(
    (key, value) => {
      onFilterChange({ ...filters, [key]: value });
    },
    [filters, onFilterChange],
  );

  const isActive = activeCount();
  const error = filterError();

  return (
    <section className="filter-bar" aria-label="Filtros de actividad">
      <div className="filter-bar__group">
        <label htmlFor="filter-status">Estado</label>
        <select
          id="filter-status"
          value={filters?.status || 'all'}
          onChange={(event) =>
            handleChange('status', event.target.value)
          }
        >
          {STATUSES.map((status) => (
            <option key={status} value={status}>
              {status === 'all' ? 'Todas' : statusLabel(status)}
            </option>
          ))}
        </select>
      </div>

      <div className="filter-bar__group">
        <label htmlFor="filter-from">Desde</label>
        <input
          id="filter-from"
          type="datetime-local"
          value={filters?.from || ''}
          onChange={(event) => handleChange('from', event.target.value)}
        />
      </div>

      <div className="filter-bar__group">
        <label htmlFor="filter-to">Hasta</label>
        <input
          id="filter-to"
          type="datetime-local"
          value={filters?.to || ''}
          onChange={(event) => handleChange('to', event.target.value)}
        />
      </div>

      <div className="filter-bar__actions">
        <button
          type="button"
          disabled={!isActive}
          onClick={onClearAll}
          aria-label="Limpiar filtros"
        >
          Limpiar filtros
        </button>
      </div>

      {isActive && (
        <p className="filter-bar__summary" role="status" aria-live="polite">
          {visibleCount} resultado{visibleCount !== 1 ? 's' : ''}
          {filters?.status && filters.status !== 'all'
            ? ` — ${statusLabel(filters.status)}`
            : ''}
        </p>
      )}

      {error && (
        <p className="filter-bar__error" role="alert">
          {error}
        </p>
      )}
    </section>
  );
}
