import { createContext, useCallback, useContext, useEffect, useState } from 'react';
import { Download, Smartphone, X } from 'lucide-react';

const PwaInstallContext = createContext(null);

function checkStandalone() {
  if (typeof window === 'undefined') return false;
  return (
    window.matchMedia?.('(display-mode: standalone)').matches ||
    window.navigator.standalone === true
  );
}

export function PwaInstallProvider({ children }) {
  const [deferredPrompt, setDeferredPrompt] = useState(null);
  const [isInstalled, setIsInstalled] = useState(checkStandalone);
  const [showHelpSheet, setShowHelpSheet] = useState(false);

  useEffect(() => {
    const media = window.matchMedia?.('(display-mode: standalone)');
    const syncInstalled = () => {
      if (checkStandalone()) {
        setIsInstalled(true);
        setDeferredPrompt(null);
        setShowHelpSheet(false);
      }
    };

    function onBeforeInstallPrompt(e) {
      e.preventDefault();
      setDeferredPrompt(e);
    }

    function onAppInstalled() {
      setIsInstalled(true);
      setDeferredPrompt(null);
      setShowHelpSheet(false);
    }

    window.addEventListener('beforeinstallprompt', onBeforeInstallPrompt);
    window.addEventListener('appinstalled', onAppInstalled);
    media?.addEventListener?.('change', syncInstalled);

    return () => {
      window.removeEventListener('beforeinstallprompt', onBeforeInstallPrompt);
      window.removeEventListener('appinstalled', onAppInstalled);
      media?.removeEventListener?.('change', syncInstalled);
    };
  }, []);

  const triggerInstall = useCallback(async () => {
    if (deferredPrompt) {
      deferredPrompt.prompt();
      try {
        const { outcome } = await deferredPrompt.userChoice;
        if (outcome === 'accepted') {
          setDeferredPrompt(null);
          setIsInstalled(true);
        }
      } catch {
        // Ignore cancelled prompt errors
      }
      return;
    }
    setShowHelpSheet(true);
  }, [deferredPrompt]);

  const ua = typeof navigator !== 'undefined' ? navigator.userAgent || '' : '';
  const isIos = /iPhone|iPad|iPod/i.test(ua);

  return (
    <PwaInstallContext.Provider
      value={{
        isInstalled,
        canInstallNatively: Boolean(deferredPrompt),
        triggerInstall,
        openHelpSheet: () => setShowHelpSheet(true),
        closeHelpSheet: () => setShowHelpSheet(false),
      }}
    >
      {children}

      {showHelpSheet && !isInstalled && (
        <div
          className="pwa-sheet-backdrop"
          role="presentation"
          onMouseDown={(e) => {
            if (e.target === e.currentTarget) setShowHelpSheet(false);
          }}
        >
          <section className="pwa-sheet" role="dialog" aria-modal="true" aria-labelledby="pwa-sheet-title">
            <div className="pwa-sheet-head">
              <div className="pwa-sheet-title-wrap">
                <Download size={18} />
                <h2 id="pwa-sheet-title">Install D-Office App</h2>
              </div>
              <button
                type="button"
                className="dc-icon-close"
                aria-label="Close install instructions"
                onClick={() => setShowHelpSheet(false)}
              >
                <X size={18} />
              </button>
            </div>

            <p className="pwa-sheet-desc">
              Install D-Office on your home screen for quick full-screen access and phone notifications.
            </p>

            <div className="pwa-sheet-steps">
              <div className={`pwa-step-card${isIos ? ' highlight' : ''}`}>
                <strong><Smartphone size={15} /> iPhone / iPad (Safari)</strong>
                <p>Tap <strong>Share</strong> (square with arrow) at the bottom bar → scroll and choose <strong>Add to Home Screen</strong>.</p>
              </div>
              <div className={`pwa-step-card${!isIos ? ' highlight' : ''}`}>
                <strong><Smartphone size={15} /> Android Chrome / Desktop</strong>
                <p>Open the browser <strong>Menu (⋮)</strong> → tap <strong>Install app</strong> or <strong>Add to Home screen</strong>.</p>
              </div>
            </div>

            <button
              type="button"
              className="pwa-sheet-done"
              onClick={() => setShowHelpSheet(false)}
            >
              Got it
            </button>
          </section>
        </div>
      )}
    </PwaInstallContext.Provider>
  );
}

export function usePwaInstall() {
  return useContext(PwaInstallContext);
}
