import { useEffect, useState } from 'react';
import { UnauthorizedError } from './api.js';

/**
 * Runs `loader` once on mount, again whenever `authEpoch` changes (after a fresh sign-in) or the optional `key`
 * changes, and on `reload()`. While it reloads, the previous data stays available. Only the latest run's
 * result is applied, so a slow earlier response never overwrites a newer one (see N8). A 401 is handled by the
 * login overlay, so it is not shown as an error here.
 */
export function useLoad(loader, authEpoch, key) {
  const [state, setState] = useState({ data: null, error: '', loading: true });
  const [reloads, setReloads] = useState(0);

  useEffect(() => {
    let cancelled = false;
    setState((s) => ({ ...s, loading: true, error: '' }));
    loader()
      .then((data) => {
        if (!cancelled) setState({ data, error: '', loading: false });
      })
      .catch((e) => {
        if (cancelled) return;
        setState((s) => ({ ...s, loading: false, error: e instanceof UnauthorizedError ? '' : e.message }));
      });
    return () => {
      cancelled = true;
    };
    // Reload only on sign-in, a new key or reload(); `loader` is a fresh closure on every render.
  }, [authEpoch, key, reloads]);

  const setData = (updater) =>
    setState((s) => ({ ...s, data: typeof updater === 'function' ? updater(s.data) : updater }));

  const reload = () => setReloads((n) => n + 1);

  return { ...state, setData, reload };
}
