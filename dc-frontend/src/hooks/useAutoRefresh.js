import { useEffect, useRef } from 'react';

const DATA_UPDATED_EVENT = 'doffice:data-updated';

/**
 * Notify any open D-Office views that data in one or more scopes changed
 * so they refresh immediately without a full browser reload.
 */
export function emitDataUpdate(scopes = ['all']) {
  const list = Array.isArray(scopes) ? scopes : [scopes];
  window.dispatchEvent(new CustomEvent(DATA_UPDATED_EVENT, { detail: { scopes: list } }));
}

/**
 * Keep page/context data synchronized automatically via background polling
 * (only when the tab is visible), window focus, network reconnect, and in-app mutations.
 */
export function useAutoRefresh(refreshFn, { intervalMs = 8000, scopes = [], enabled = true } = {}) {
  const fnRef = useRef(refreshFn);
  fnRef.current = refreshFn;

  const scopesKey = Array.isArray(scopes) ? scopes.join(',') : String(scopes || '');

  useEffect(() => {
    if (!enabled) return undefined;

    const trigger = () => {
      if (document.visibilityState === 'hidden') return;
      if (typeof navigator !== 'undefined' && navigator.onLine === false) return;
      fnRef.current?.();
    };

    const timer = window.setInterval(trigger, intervalMs);

    function onVisibilityChange() {
      if (document.visibilityState === 'visible') {
        trigger();
      }
    }

    function onFocus() {
      trigger();
    }

    function onOnline() {
      trigger();
    }

    const watchedScopes = scopesKey ? scopesKey.split(',').filter(Boolean) : [];
    function onDataUpdated(e) {
      const eventScopes = e?.detail?.scopes || [];
      if (
        watchedScopes.length === 0 ||
        eventScopes.includes('all') ||
        eventScopes.some((s) => watchedScopes.includes(s))
      ) {
        trigger();
      }
    }

    document.addEventListener('visibilitychange', onVisibilityChange);
    window.addEventListener('focus', onFocus);
    window.addEventListener('online', onOnline);
    window.addEventListener(DATA_UPDATED_EVENT, onDataUpdated);

    return () => {
      window.clearInterval(timer);
      document.removeEventListener('visibilitychange', onVisibilityChange);
      window.removeEventListener('focus', onFocus);
      window.removeEventListener('online', onOnline);
      window.removeEventListener(DATA_UPDATED_EVENT, onDataUpdated);
    };
  }, [intervalMs, scopesKey, enabled]);
}
