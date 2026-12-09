import { useEffect, useRef, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { ShieldCheck } from 'lucide-react';
import { useAuth } from '../context/AuthContext';
import BrandMark from './BrandMark';
import { EyeIcon, EyeOffIcon } from './icons';

export default function AppLockScreen() {
  const { user, unlockSession, logout } = useAuth();
  const navigate = useNavigate();

  const [code, setCode] = useState('');
  const [showCode, setShowCode] = useState(false);
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(false);
  const [slowWake, setSlowWake] = useState(false);
  const wakeTimerRef = useRef(null);

  useEffect(() => {
    return () => {
      if (wakeTimerRef.current) clearTimeout(wakeTimerRef.current);
    };
  }, []);

  function handleCodeChange(e) {
    const cleaned = e.target.value.replace(/\D/g, '').slice(0, 8);
    setCode(cleaned);
  }

  async function handleSubmit(e) {
    e.preventDefault();
    if (!code || loading) return;
    setError('');
    setSlowWake(false);
    setLoading(true);
    wakeTimerRef.current = window.setTimeout(() => {
      setSlowWake(true);
    }, 3500);

    try {
      await unlockSession(code);
    } catch (err) {
      setError(err?.message || 'Unable to verify login code. Please try again.');
    } finally {
      if (wakeTimerRef.current) {
        clearTimeout(wakeTimerRef.current);
        wakeTimerRef.current = null;
      }
      setSlowWake(false);
      setLoading(false);
    }
  }

  function handleForgotCode() {
    logout();
    navigate('/login', { replace: true });
  }

  return (
    <div className="app-lock-page">
      <main className="app-lock-card">
        <div className="app-lock-brand">
          <BrandMark size="lg" />
        </div>

        <div className="app-lock-badge">
          <ShieldCheck size={14} />
          <span>Session Lock</span>
        </div>

        <h1>Enter Login Code</h1>
        <p className="app-lock-subtitle">
          Signed in as <strong>{user?.name || user?.email}</strong>. Enter your login code to continue.
        </p>

        <form onSubmit={handleSubmit}>
          <label className="app-lock-input-wrap">
            <input
              type={showCode ? 'text' : 'password'}
              inputMode="numeric"
              pattern="[0-9]*"
              autoComplete="one-time-code"
              maxLength={8}
              placeholder="Enter 4–8 digit code"
              value={code}
              onChange={handleCodeChange}
              autoFocus
              required
            />
            <button
              type="button"
              className="app-lock-toggle"
              aria-label={showCode ? 'Hide login code' : 'Show login code'}
              onClick={() => setShowCode(!showCode)}
            >
              {showCode ? <EyeIcon /> : <EyeOffIcon />}
            </button>
          </label>

          <button className="app-lock-submit" type="submit" disabled={loading || code.length < 4}>
            {loading ? 'Unlocking...' : 'Unlock D-Office'}
          </button>

          {loading && slowWake && (
            <p className="app-lock-wake-hint" role="status">
              Waking up the server, this can take up to a minute...
            </p>
          )}

          {error && (
            <div className="app-lock-error" role="alert">
              {error}
            </div>
          )}
        </form>

        <div className="app-lock-forgot">
          <button type="button" className="app-lock-forgot-btn" onClick={handleForgotCode}>
            Forgot code? Log out and sign in with password
          </button>
        </div>
      </main>
    </div>
  );
}
