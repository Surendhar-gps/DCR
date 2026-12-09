import { Download } from 'lucide-react';
import { usePwaInstall } from '../context/PwaInstallContext';

export default function InstallAppPrompt() {
  const { isInstalled, triggerInstall } = usePwaInstall();

  if (isInstalled) {
    return null;
  }

  return (
    <div className="install-app-wrap desktop-only-install">
      <button
        type="button"
        className="install-app-btn"
        onClick={triggerInstall}
        title="Install D-Office as an app"
      >
        <Download size={15} />
        <span>Install app</span>
      </button>
    </div>
  );
}
