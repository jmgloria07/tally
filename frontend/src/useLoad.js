import { useEffect, useState } from 'react';
import { UnauthorizedError } from './api.js';

/**
 * Runs `loader` once on mount, again whenever `authEpoch` changes (after a fresh sign-in), and on `reload()`.
 * While it reloads, the previous data stays available. A 401 is handled by the login overlay, so it is not
 * shown as an error here.
 */
export function useLoad(loader, authEpoch) {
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
    // Reload only on sign-in or reload(); `loader` is a fresh closure on every render.
  }, [authEpoch, reloads]);

  const setData = (updater) =>
    setState((s) => ({ ...s, data: typeof updater === 'function' ? updater(s.data) : updater }));

  const reload = () => setReloads((n) => n + 1);

  return { ...state, setData, reload };
}
