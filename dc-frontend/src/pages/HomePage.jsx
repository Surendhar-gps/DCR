import { Link } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';
import Avatar from '../components/Avatar';
import { BookIcon, BarChartIcon, CalendarCheckIcon } from '../components/icons';
import '../styles/HomePage.css';
import '../styles/HomeCards.css';

const QUICK_LINKS = [
  { to: '/learn', title: 'Learn', text: 'Browse & preview shared resources', Icon: BookIcon },
  { to: '/spark-ai', title: 'Spark AI', text: 'Attach resources with / and ask AI', Icon: CalendarCheckIcon },
  { to: '/groups', title: 'Groups', text: 'Collaborate with tasks & to-do lists', Icon: BarChartIcon },
];

function HomePage() {
  const { user } = useAuth();
  const firstName = user.name.trim().split(' ')[0];

  return (
    <div className="home-stack">
      <section className="welcome welcome-clean" aria-labelledby="welcomeHeading">
        <div className="welcome-copy">
          <div style={{ display: 'flex', alignItems: 'center', gap: 14, flexWrap: 'wrap' }}>
            <Avatar src={user?.profileImage} name={user?.name} size={52} />
            <div style={{ minWidth: 0 }}>
              <p className="eyebrow">Welcome Back,</p>
              <h1 id="welcomeHeading">{firstName}!</h1>
            </div>
          </div>
          <p className="welcome-subtitle">Glad to have you back on D-Office.</p>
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
    </div>
  );
}

export default HomePage;
