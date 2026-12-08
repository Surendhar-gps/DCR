import { useEffect, useState } from 'react';
import { Download, X } from 'lucide-react';

const DISMISSED_KEY = 'doffice_install_dismissed';

export default function InstallAppPrompt() {
  const [deferredPrompt, setDeferredPrompt] = useState(null);
  const [showIosHint, setShowIosHint] = useState(false);
  const [dismissed, setDismissed] = useState(() => localStorage.getItem(DISMISSED_KEY) === '1');

  useEffect(() => {
    const isStandalone =
      window.matchMedia('(display-mode: standalone)').matches || window.navigator.standalone === true;
    if (isStandalone) return;

    const ua = window.navigator.userAgent || '';
    const isIos = /iPhone|iPad|iPod/i.test(ua) && !window.MSStream;
    if (isIos && !dismissed) {
      setShowIosHint(true);
    }

    function onBeforeInstallPrompt(e) {
      e.preventDefault();
      setDeferredPrompt(e);
    }

    function onAppInstalled() {
      setDeferredPrompt(null);
      setShowIosHint(false);
    }

    window.addEventListener('beforeinstallprompt', onBeforeInstallPrompt);
    window.addEventListener('appinstalled', onAppInstalled);
    return () => {
      window.removeEventListener('beforeinstallprompt', onBeforeInstallPrompt);
      window.removeEventListener('appinstalled', onAppInstalled);
    };
  }, [dismissed]);

  async function handleInstallClick() {
    if (!deferredPrompt) return;
    deferredPrompt.prompt();
    const { outcome } = await deferredPrompt.userChoice;
    if (outcome === 'accepted') {
      setDeferredPrompt(null);
    }
  }

  function dismiss() {
    localStorage.setItem(DISMISSED_KEY, '1');
    setDismissed(true);
    setShowIosHint(false);
  }

  if (dismissed || (!deferredPrompt && !showIosHint)) {
    return null;
  }

  return (
    <div className="install-app-wrap">
      {deferredPrompt ? (
        <button
          type="button"
          className="install-app-btn"
          onClick={handleInstallClick}
          title="Install D-Office as an app"
        >
          <Download size={15} />
          <span>Install app</span>
        </button>
      ) : (
        <div className="install-ios-hint" role="note">
          <span>Tap Share → Add to Home Screen to install</span>
          <button type="button" onClick={dismiss} aria-label="Dismiss install hint">
            <X size={14} />
          </button>
        </div>
      )}
    </div>
  );
}
