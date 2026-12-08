import { Link } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';
import { BookIcon, BarChartIcon, CalendarCheckIcon } from '../components/icons';
import '../styles/HomePage.css';
import '../styles/HomeCards.css';

const QUICK_LINKS = [
  { to: '/learn', title: 'Learn', text: 'Browse & preview shared resources', Icon: BookIcon },
  { to: '/spark-ai', title: 'Spark AI', text: 'Attach resources with / and ask AI', Icon: CalendarCheckIcon },
  { to: '/groups', title: 'Groups', text: 'Collaborate with tasks & to-do lists', Icon: BarChartIcon },
];

function DOfficeHeroArt() {
  return (
    <svg
      className="hero-art doffice-hero-svg"
      viewBox="0 0 680 420"
      role="img"
      aria-label="Modern D- Office workstation with monitor, keyboard, books, and geometric accents"
    >
      <defs>
        <linearGradient id="doffice-bg-glow" x1="0" y1="0" x2="1" y2="1">
          <stop offset="0%" stopColor="#eff6ff" />
          <stop offset="100%" stopColor="#f5f5f5" />
        </linearGradient>
        <linearGradient id="doffice-screen" x1="0" y1="0" x2="1" y2="1">
          <stop offset="0%" stopColor="#ffffff" />
          <stop offset="100%" stopColor="#f1f5f9" />
        </linearGradient>
      </defs>

      {/* Soft backdrop & desk surface */}
      <circle cx="385" cy="185" r="165" fill="url(#doffice-bg-glow)" stroke="rgba(37, 99, 235, 0.2)" strokeWidth="1.5" strokeDasharray="6 6" />
      <ellipse cx="340" cy="364" rx="295" ry="26" fill="#eceff4" stroke="rgba(37, 99, 235, 0.28)" strokeWidth="1.5" />

      {/* Stacked folders / books on left */}
      <g transform="translate(76 268)">
        <rect x="8" y="42" width="138" height="32" rx="9" fill="#111111" stroke="#2563eb" strokeWidth="1.8" />
        <rect x="18" y="50" width="114" height="16" rx="4" fill="#ffffff" />
        <rect x="2" y="10" width="134" height="30" rx="9" fill="#ffffff" stroke="#2563eb" strokeWidth="1.8" />
        <line x1="20" y1="25" x2="112" y2="25" stroke="#d4d4d4" strokeWidth="3" strokeLinecap="round" />
      </g>

      {/* Pen cup */}
      <g transform="translate(216 254)">
        <path d="M12 0 L20 34" stroke="#2563eb" strokeWidth="5" strokeLinecap="round" />
        <path d="M28 -6 L24 34" stroke="#111111" strokeWidth="5" strokeLinecap="round" />
        <rect x="4" y="28" width="38" height="48" rx="8" fill="#ffffff" stroke="#2563eb" strokeWidth="1.8" />
      </g>

      {/* Main Studio Display */}
      <g transform="translate(245 78)">
        {/* Stand */}
        <path d="M142 198 L168 198 L178 248 L132 248 Z" fill="#d4d4d4" stroke="#2563eb" strokeWidth="1.5" />
        <rect x="108" y="246" width="94" height="10" rx="5" fill="#111111" />

        {/* Bezel & Screen */}
        <rect x="8" y="8" width="294" height="196" rx="18" fill="#111111" stroke="#2563eb" strokeWidth="2.4" />
        <rect x="20" y="20" width="270" height="168" rx="10" fill="url(#doffice-screen)" />

        {/* Window controls inside screen */}
        <circle cx="38" cy="34" r="3.5" fill="#111111" />
        <circle cx="50" cy="34" r="3.5" fill="#2563eb" />
        <circle cx="62" cy="34" r="3.5" fill="#a3a3a3" />
        <line x1="28" y1="46" x2="282" y2="46" stroke="#e5e7eb" strokeWidth="1.5" />

        {/* D- Office Center Brand on Screen */}
        <rect x="66" y="74" width="38" height="38" rx="10" fill="#111111" stroke="#2563eb" strokeWidth="2" />
        <path d="M77 83h5.5c4 0 6.8 2.8 6.8 7.5s-2.8 7.5-6.8 7.5H77V83Z" fill="none" stroke="#ffffff" strokeWidth="2.5" strokeLinejoin="round" />
        <text x="115" y="102" fontSize="29" fontWeight="800" fill="#111111" letterSpacing="-1">
          D- Office
        </text>
        <rect x="76" y="128" width="158" height="8" rx="4" fill="#e5e7eb" />
        <rect x="76" y="128" width="94" height="8" rx="4" fill="#2563eb" />
        <rect x="98" y="146" width="114" height="7" rx="3.5" fill="#d4d4d4" />
      </g>

      {/* Sleek Keyboard & Mouse */}
      <g transform="translate(274 344)">
        <rect x="0" y="0" width="176" height="18" rx="6" fill="#ffffff" stroke="#2563eb" strokeWidth="1.6" />
        <line x1="14" y1="9" x2="162" y2="9" stroke="#525252" strokeWidth="3" strokeDasharray="8 6" strokeLinecap="round" />
        <rect x="194" y="0" width="32" height="18" rx="9" fill="#ffffff" stroke="#2563eb" strokeWidth="1.6" />
        <line x1="210" y1="4" x2="210" y2="9" stroke="#2563eb" strokeWidth="2" strokeLinecap="round" />
      </g>

      {/* Minimal monochrome plant */}
      <g transform="translate(550 156)">
        <path d="M32 132 C16 94 6 66 2 44 C24 52 40 82 32 132Z" fill="#262626" />
        <path d="M36 132 C42 82 60 54 78 38 C76 68 62 100 36 132Z" fill="#111111" />
        <path d="M34 132 C26 102 32 76 38 56 C46 78 46 104 34 132Z" fill="#2563eb" opacity="0.85" />
        <path d="M12 130 H58 L51 186 Q49 196 35 196 Q21 196 19 186 Z" fill="#ffffff" stroke="#2563eb" strokeWidth="1.8" />
      </g>
    </svg>
  );
}

function HomePage() {
  const { user } = useAuth();
  const firstName = user.name.trim().split(' ')[0];

  return (
    <>
      <section className="welcome" aria-labelledby="welcomeHeading">
        <div className="welcome-copy">
          <p className="eyebrow">Welcome Back,</p>
          <h1 id="welcomeHeading">{firstName}!</h1>
          <p className="welcome-subtitle">Glad to have you back on D- Office.</p>
        </div>
        <div className="hero-stage">
          <DOfficeHeroArt />
        </div>
      </section>

      <section className="quick-panel" aria-label="Quick access">
        {QUICK_LINKS.map(({ to, title, text, Icon }) => (
          <Link className="quick-card" to={to} key={to}>
            <span className="quick-icon"><Icon /></span>
            <div>
              <h2>{title}</h2>
              <p>{text}</p>
            </div>
          </Link>
        ))}
      </section>
    </>
  );
}

export default HomePage;
