import { useEffect, useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { isApiAwake } from '../api/client';

/** An awake server answers well within this, so normal visits never see the notice. */
const SHOW_AFTER_MS = 2500;

/**
 * The demo's free API server sleeps when idle. Asking for its health wakes it, so it can
 * start while the visitor is still reading; until it answers, this explains the wait.
 */
export function ServerNotice() {
  const [slow, setSlow] = useState(false);
  const awake = useQuery({
    queryKey: ['api-awake'],
    queryFn: isApiAwake,
    refetchInterval: query => (query.state.data ? false : 5000),
    staleTime: Infinity,
  });

  useEffect(() => {
    const timer = setTimeout(() => setSlow(true), SHOW_AFTER_MS);
    return () => clearTimeout(timer);
  }, []);

  if (awake.data || !slow) return null;
  return (
    <p className="notice server-notice" role="status">
      The demo server is waking up. This can take a minute or two, and logging in will work once it's ready.
    </p>
  );
}
