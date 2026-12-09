import { useEffect, useState } from 'react';
import { api, UnauthorizedError } from './api.js';
import { readJson, writeJson } from './storage.js';

/** The rows-per-page choices (see P5). The smallest one also decides when the pager is hidden. */
export const PAGE_SIZES = [10, 20, 50];

function storedSize(key, fallback) {
  const { ok, value } = readJson(key);
  return ok && PAGE_SIZES.includes(value) ? value : fallback;
}

/**
 * One server-paged list: `GET <path>?page=&size=` returning `{items, total}` (see P1, P2, P8).
 *
 * Opens on the first page at every mount; the page position is never stored (see P6). The page size is a
 * preference, remembered per `listKey` in localStorage (see P5). While a page loads, the previous items stay
 * available so the list doesn't collapse. Only the latest request's response is applied. A page that comes back
 * empty while the list isn't (rows deleted, here or elsewhere) is replaced by the last page.
 */
export function usePagedList(path, listKey, defaultSize, authEpoch) {
  const sizeKey = `tally.pageSize.${listKey}`;
  const [size, setSizeState] = useState(() => storedSize(sizeKey, defaultSize));
  const [page, setPageState] = useState(0);
  const [reloads, setReloads] = useState(0);
  const [state, setState] = useState({ items: null, total: null, loading: true, error: '' });

  useEffect(() => {
    let cancelled = false; // set when a newer request starts or the tab unmounts: drop this response
    setState((s) => ({ ...s, loading: true, error: '' }));
    api(`${path}?page=${page}&size=${size}`)
      .then((data) => {
        if (cancelled) return;
        const lastPage = Math.max(0, Math.ceil(data.total / size) - 1);
        if (data.items.length === 0 && page > lastPage) {
          setPageState(lastPage); // past the end (see P6): this effect runs again for the last page
          return;
        }
        setState({ items: data.items, total: data.total, loading: false, error: '' });
      })
      .catch((e) => {
        if (cancelled) return;
        setState((s) => ({ ...s, loading: false, error: e instanceof UnauthorizedError ? '' : e.message }));
      });
    return () => {
      cancelled = true;
    };
  }, [path, page, size, reloads, authEpoch]);

  return {
    ...state,
    page,
    size,
    /** True while a later page loads over items already on screen (they are shown dimmed). */
    refreshing: state.loading && state.items !== null,
    setPage: (next) => setPageState(next),
    setSize: (next) => {
      writeJson(sizeKey, next);
      setSizeState(next);
      setPageState(0);
    },
    /** Loads the current page again, e.g. after an edit or delete (see P7). */
    refetch: () => setReloads((n) => n + 1),
    /** Goes to the first page and loads it, e.g. after a create (see P7). */
    firstPage: () => {
      setPageState(0);
      setReloads((n) => n + 1);
    },
  };
}
