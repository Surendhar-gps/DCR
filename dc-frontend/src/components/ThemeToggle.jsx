import { Monitor, Moon, Sun } from 'lucide-react';
import { useTheme } from '../context/ThemeContext';

const OPTIONS = [
  { id: 'light', label: 'Light', Icon: Sun },
  { id: 'dark', label: 'Dark', Icon: Moon },
  { id: 'system', label: 'System', Icon: Monitor },
];

export default function ThemeToggle() {
  const { mode, setMode } = useTheme();
  const currentIndex = Math.max(0, OPTIONS.findIndex((o) => o.id === mode));
  const current = OPTIONS[currentIndex];
  const next = OPTIONS[(currentIndex + 1) % OPTIONS.length];

  return (
    <>
      <div className="theme-toggle theme-toggle-desktop" role="group" aria-label="Theme mode">
        {OPTIONS.map(({ id, label, Icon }) => {
          const active = mode === id;
          return (
            <button
              key={id}
              type="button"
              className={`theme-toggle-btn${active ? ' active' : ''}`}
              onClick={() => setMode(id)}
              aria-pressed={active}
              title={`${label} theme`}
              aria-label={`${label} theme`}
            >
              <Icon size={15} strokeWidth={2} />
              <span className="theme-toggle-label">{label}</span>
            </button>
          );
        })}
      </div>

      <button
        type="button"
        className="icon-button theme-toggle-compact"
        onClick={() => setMode(next.id)}
        title={`Theme: ${current.label} (tap to switch to ${next.label})`}
        aria-label={`Theme: ${current.label}. Switch to ${next.label} theme`}
      >
        <current.Icon size={18} strokeWidth={2} />
      </button>
    </>
  );
}
