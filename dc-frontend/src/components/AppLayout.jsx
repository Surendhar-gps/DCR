import { useEffect, useRef, useState } from 'react';
import { Link, NavLink, Outlet, useLocation, useNavigate } from 'react-router-dom';
import { Download, StickyNote } from 'lucide-react';
import { executeEmailReminderDone, executeEmailReminderSnooze } from '../services/api';
import { useAuth } from '../context/AuthContext';
import { useNotifications } from '../context/NotificationContext';
import { usePwaInstall } from '../context/PwaInstallContext';
import ChatbotWidget from './ChatbotWidget';
import BrandMark from './BrandMark';
import ThemeToggle from './ThemeToggle';
import InstallAppPrompt from './InstallAppPrompt';
import Avatar from './Avatar';
import { emitDataUpdate } from '../hooks/useAutoRefresh';
import {
  DashboardIcon,
  UserIcon,
  LogoutIcon,
  BellIcon,
  ChevronDownIcon,
  ResourcesIcon,
  UploadIcon,
  ChatIcon,
  SparklesIcon,
  GroupsIcon,
  ReminderIcon,
} from './icons';
import '../styles/AppLayout.css';
import '../styles/AppCards.css';

const NAV_ITEMS = [
  { to: '/', label: 'Dashboard', Icon: DashboardIcon, end: true },
  { to: '/learn', label: 'Learn', Icon: ResourcesIcon },
  { to: '/upload', label: 'Upload', Icon: UploadIcon },
  { to: '/chat', label: 'Chat', Icon: ChatIcon },
  { to: '/spark-ai', label: 'Spark AI', Icon: SparklesIcon },
  { to: '/groups', label: 'Groups', Icon: GroupsIcon },
  { to: '/notes', label: 'Notes', Icon: StickyNote },
  { to: '/reminders', label: 'Reminders', Icon: ReminderIcon },
  { to: '/profile', label: 'Profile', Icon: UserIcon },
];

function MenuIcon() {
  return (
    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" aria-hidden="true">
      <path d="M4 7h16M4 12h16M4 17h16" />
    </svg>
  );
}

function CloseIcon() {
  return (
    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" aria-hidden="true">
      <path d="M6 6l12 12M18 6L6 18" />
    </svg>
  );
}

function AppLayout() {
  const { user, logout } = useAuth();
  const { unreadCount } = useNotifications();
  const { isInstalled, triggerInstall } = usePwaInstall();
  const navigate = useNavigate();
  const { pathname } = useLocation();

  const [menuOpen, setMenuOpen] = useState(false);
  const [drawerOpen, setDrawerOpen] = useState(false);
  const menuRef = useRef(null);

  useEffect(() => {
    function handleClickOutside(e) {
      if (menuRef.current && !menuRef.current.contains(e.target)) {
        setMenuOpen(false);
      }
    }
    document.addEventListener('click', handleClickOutside);
    return () => document.removeEventListener('click', handleClickOutside);
  }, []);

  useEffect(() => {
    setDrawerOpen(false);
    emitDataUpdate(['notifications', 'resources']);
  }, [pathname]);

  useEffect(() => {
    if (!('serviceWorker' in navigator)) return undefined;
    function onSwMessage(event) {
      const msg = event.data;
      if (!msg || msg.type !== 'REMINDER_PUSH_ACTION' || !msg.token) return;
      const run =
        msg.action === 'snooze'
          ? executeEmailReminderSnooze(msg.token, msg.minutes || 10)
          : executeEmailReminderDone(msg.token);
      run
        .then(() => emitDataUpdate(['reminders', 'notifications']))
        .catch(() => {});
    }
    navigator.serviceWorker.addEventListener('message', onSwMessage);
    return () => navigator.serviceWorker.removeEventListener('message', onSwMessage);
  }, []);

  useEffect(() => {
    if (!drawerOpen) return undefined;

    function handleKeyDown(e) {
      if (e.key === 'Escape') setDrawerOpen(false);
    }

    const previousOverflow = document.body.style.overflow;
    document.body.style.overflow = 'hidden';
    document.addEventListener('keydown', handleKeyDown);

    return () => {
      document.body.style.overflow = previousOverflow;
      document.removeEventListener('keydown', handleKeyDown);
    };
  }, [drawerOpen]);

  function handleLogout() {
    setDrawerOpen(false);
    logout();
    navigate('/login');
  }

  const displayName = user.name.trim();
  const firstName = displayName.split(' ')[0];
  const initial = displayName.charAt(0).toUpperCase();

  const current = NAV_ITEMS.find((item) =>
    item.end ? pathname === item.to : pathname.startsWith(item.to)
  );

  return (
    <div className="app-shell">
      <header className="topbar">
        <button
          className="menu-button"
          type="button"
          aria-label="Open menu"
          aria-expanded={drawerOpen}
          aria-controls="app-sidebar"
          onClick={() => setDrawerOpen(true)}
        >
          <MenuIcon />
        </button>

        <Link className="brand" to="/" aria-label="D-Office home">
          <BrandMark />
        </Link>
        <div className="top-divider" aria-hidden="true" />

        {current && (
          <div className="page-label">
            <current.Icon />
            <span>{current.label}</span>
          </div>
        )}

        <div className="top-spacer" />

        <InstallAppPrompt />
        <ThemeToggle />

        <Link
          className="icon-button"
          to="/notifications"
          aria-label={unreadCount > 0 ? `Notifications, ${unreadCount} unread` : 'Notifications'}
          title="Notifications"
        >
          <BellIcon />
          {unreadCount > 0 && (
            <span className="notification-count">
              {unreadCount > 99 ? '99+' : unreadCount}
            </span>
          )}
        </Link>

        <div className="profile-wrap" ref={menuRef}>
          <button
            className="profile-button"
            type="button"
            aria-expanded={menuOpen}
            onClick={() => setMenuOpen(!menuOpen)}
          >
            <Avatar src={user?.profileImage} name={displayName} size={30} />
            <span>{firstName}</span>
            <ChevronDownIcon />
          </button>
          <nav className={`profile-menu${menuOpen ? ' open' : ''}`} aria-label="Profile menu">
            <Link to="/profile" onClick={() => setMenuOpen(false)}>My Profile</Link>
            <button type="button" onClick={handleLogout}>Logout</button>
          </nav>
        </div>
      </header>

      {drawerOpen && (
        <div
          className="drawer-backdrop"
          onClick={() => setDrawerOpen(false)}
          aria-hidden="true"
        />
      )}

      <div className="app-layout">
        <aside
          id="app-sidebar"
          className={`sidebar${drawerOpen ? ' open' : ''}`}
        >
          <div className="drawer-head">
            <BrandMark />
            <button
              className="drawer-close"
              type="button"
              aria-label="Close menu"
              onClick={() => setDrawerOpen(false)}
            >
              <CloseIcon />
            </button>
          </div>

          <nav className="nav-list" aria-label="Main navigation">
            {NAV_ITEMS.map(({ to, label, Icon, end }) => (
              <NavLink
                key={to}
                to={to}
                end={end}
                className={({ isActive }) => `nav-link${isActive ? ' active' : ''}`}
              >
                <Icon />
                {label}
              </NavLink>
            ))}
            <div className="nav-separator" />
            {!isInstalled && (
              <div className="mobile-only-nav">
                <button
                  className="nav-link"
                  type="button"
                  onClick={() => {
                    setDrawerOpen(false);
                    triggerInstall();
                  }}
                >
                  <Download size={19} strokeWidth={1.9} />
                  Install app
                </button>
              </div>
            )}
            <button className="nav-link" type="button" onClick={handleLogout}>
              <LogoutIcon />
              Logout
            </button>
          </nav>
        </aside>

        <main className="main">
          <Outlet />
        </main>
      </div>

      <ChatbotWidget />
    </div>
  );
}

export default AppLayout;
