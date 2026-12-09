import { PAGE_SIZES } from '../usePagedList.js';

/**
 * Rows-per-page choice plus Prev / position / Next for a `usePagedList` list (see P5). Hidden when the list has
 * no more entries than the smallest page size: there is nothing to page or resize.
 */
export default function Pager({ list }) {
  const { page, size, total, loading, setPage, setSize } = list;
  if (total === null || total <= PAGE_SIZES[0]) return null;

  const lastPage = Math.ceil(total / size) - 1;
  const first = page * size + 1;
  const last = Math.min(total, (page + 1) * size);

  // The pager sits below a long list: bring the list's heading back into view (see P6).
  function go(event, change) {
    change();
    event.currentTarget.closest('.table-panel')?.scrollIntoView({ behavior: 'smooth', block: 'start' });
  }

  return (
    <div className="pager">
      <label className="pager-size">
        Rows
        <select value={size} disabled={loading} onChange={(e) => go(e, () => setSize(Number(e.target.value)))}>
          {PAGE_SIZES.map((n) => (
            <option key={n} value={n}>
              {n}
            </option>
          ))}
        </select>
      </label>
      <div className="pager-nav">
        <button
          type="button"
          className="button button-outline"
          disabled={loading || page === 0}
          onClick={(e) => go(e, () => setPage(page - 1))}
        >
          ‹ Prev
        </button>
        <span className="pager-position" aria-live="polite">
          {first}–{last} of {total}
        </span>
        <button
          type="button"
          className="button button-outline"
          disabled={loading || page >= lastPage}
          onClick={(e) => go(e, () => setPage(page + 1))}
        >
          Next ›
        </button>
      </div>
    </div>
  );
}
