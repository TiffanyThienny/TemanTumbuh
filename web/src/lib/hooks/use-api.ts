"use client";

import { useCallback, useEffect, useEffectEvent, useState } from "react";

export interface QueryState<T> {
  data: T | undefined;
  error: unknown;
  loading: boolean;
  reload: () => void;
}

/**
 * Minimal data-fetching hook. `deps` identify the request (filters, page, ids);
 * previous data stays visible while a new request is loading or after an error.
 * Private data: nothing is cached across mounts.
 */
export function useApi<T>(fetcher: (signal: AbortSignal) => Promise<T>, deps: readonly unknown[]): QueryState<T> {
  const [nonce, setNonce] = useState(0);
  const key = JSON.stringify(deps) + "#" + nonce;
  const [state, setState] = useState<{ key: string | null; data: T | undefined; error: unknown }>({
    key: null,
    data: undefined,
    error: null,
  });

  const run = useEffectEvent((signal: AbortSignal) => fetcher(signal));

  useEffect(() => {
    const ac = new AbortController();
    run(ac.signal).then(
      (data) => {
        if (!ac.signal.aborted) setState({ key, data, error: null });
      },
      (error: unknown) => {
        if (!ac.signal.aborted) setState((s) => ({ key, data: s.data, error }));
      },
    );
    return () => ac.abort();
  }, [key]);

  const reload = useCallback(() => setNonce((n) => n + 1), []);
  return { data: state.data, error: state.key === key ? state.error : null, loading: state.key !== key, reload };
}
