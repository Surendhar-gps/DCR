import { useEffect, useState } from 'react';
import { Link, Navigate, useNavigate } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';
import { getRegistrationStatus, startRegistration, verifyRegistration } from '../services/api';
import {
  UserIcon,
  MailIcon,
  LockIcon,
  EyeIcon,
  EyeOffIcon,
  CampusIcon,
  ChevronDownIcon,
  AlertIcon,
} from '../components/icons';
import BrandMark from '../components/BrandMark';
import '../styles/auth.css';

const PENDING_REG_KEY = 'doffice_pending_reg';
const CLOSED_MESSAGE = 'Registration is closed. This app is limited to two users.';

function loadPendingSession() {
  try {
    const raw = sessionStorage.getItem(PENDING_REG_KEY);
    if (!raw) return null;
    const parsed = JSON.parse(raw);
    return parsed?.pendingId ? parsed : null;
  } catch {
    return null;
  }
}

function RegisterPage() {
  const { user, completeRegistration } = useAuth();
  const navigate = useNavigate();

  const [statusLoading, setStatusLoading] = useState(true);
  const [registrationOpen, setRegistrationOpen] = useState(true);
  const [closedMessage, setClosedMessage] = useState(CLOSED_MESSAGE);

  const [pending, setPending] = useState(loadPendingSession);
  const [form, setForm] = useState({ name: '', email: '', password: '', campus: '' });
  const [showPassword, setShowPassword] = useState(false);

  const [verificationCode, setVerificationCode] = useState('');
  const [showCode, setShowCode] = useState(false);

  const [error, setError] = useState('');
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    let active = true;
    async function checkStatus() {
      try {
        const res = await getRegistrationStatus();
        if (!active) return;
        if (res && res.open === false) {
          setRegistrationOpen(false);
          setClosedMessage(res.message || CLOSED_MESSAGE);
          sessionStorage.removeItem(PENDING_REG_KEY);
          setPending(null);
        } else {
          setRegistrationOpen(true);
        }
      } catch {
        if (active) setRegistrationOpen(true);
      } finally {
        if (active) setStatusLoading(false);
      }
    }
    checkStatus();
    return () => {
      active = false;
    };
  }, []);

  function handleChange(e) {
    setForm({ ...form, [e.target.name]: e.target.value });
  }

  async function handleStartSubmit(e) {
    e.preventDefault();
    setError('');
    setLoading(true);
    try {
      const res = await startRegistration(form);
      const nextPending = { pendingId: res.pendingId, email: res.email };
      sessionStorage.setItem(PENDING_REG_KEY, JSON.stringify(nextPending));
      setPending(nextPending);
      setVerificationCode('');
    } catch (err) {
      if (err.status === 403 || String(err.message).includes('limited to two users')) {
        setRegistrationOpen(false);
        setClosedMessage(err.message || CLOSED_MESSAGE);
      } else {
        setError(err.message || 'Unable to start registration.');
      }
    } finally {
      setLoading(false);
    }
  }

  async function handleVerifySubmit(e) {
    e.preventDefault();
    if (!pending?.pendingId) return;
    setError('');
    setLoading(true);
    try {
      const loginData = await verifyRegistration(pending.pendingId, verificationCode);
      sessionStorage.removeItem(PENDING_REG_KEY);
      completeRegistration(loginData);
      navigate('/', { replace: true });
    } catch (err) {
      if (err.status === 403 || String(err.message).includes('limited to two users')) {
        sessionStorage.removeItem(PENDING_REG_KEY);
        setPending(null);
        setRegistrationOpen(false);
        setClosedMessage(err.message || CLOSED_MESSAGE);
      } else {
        setError(err.message || 'Invalid verification code');
      }
    } finally {
      setLoading(false);
    }
  }

  function handleStartOver() {
    sessionStorage.removeItem(PENDING_REG_KEY);
    setPending(null);
    setVerificationCode('');
    setError('');
  }

  if (user) return <Navigate to="/" replace />;

  return (
    <div className="auth-page">
      <div className="wave top" aria-hidden="true" />
      <div className="wave bottom" aria-hidden="true" />

      <main className="auth-card register">
        <div className="auth-brand-wrap"><BrandMark size="lg" /></div>
        <h1>{pending ? 'Verification Code' : 'Create Your Account'}</h1>
        <p className="auth-subtitle">
          {pending
            ? `Enter your verification code for ${pending.email}`
            : 'Join D-Office and get started'}
        </p>

        {statusLoading ? (
          <p className="auth-subtitle">Checking registration availability...</p>
        ) : !registrationOpen ? (
          <div className="register-closed-box" role="status">
            {closedMessage}
          </div>
        ) : !pending ? (
          <form onSubmit={handleStartSubmit}>
            <label className="field">
              <UserIcon />
              <input
                type="text"
                name="name"
                placeholder="Full Name"
                autoComplete="name"
                value={form.name}
                onChange={handleChange}
                required
              />
            </label>

            <label className="field">
              <MailIcon />
              <input
                type="email"
                name="email"
                placeholder="Email Address"
                autoComplete="email"
                value={form.email}
                onChange={handleChange}
                required
              />
            </label>

            <label className="field">
              <LockIcon />
              <input
                type={showPassword ? 'text' : 'password'}
                name="password"
                placeholder="Password (min 8 characters)"
                autoComplete="new-password"
                minLength={8}
                value={form.password}
                onChange={handleChange}
                required
              />
              <button
                className="toggle-password"
                type="button"
                aria-label={showPassword ? 'Hide password' : 'Show password'}
                onClick={() => setShowPassword(!showPassword)}
              >
                {showPassword ? <EyeIcon /> : <EyeOffIcon />}
              </button>
            </label>

            <label className="field">
              <CampusIcon />
              <select name="campus" value={form.campus} onChange={handleChange} required>
                <option value="" disabled>Campus</option>
                <option value="PSG Institute of Technology and Applied Research">
                  PSG Institute of Technology and Applied Research
                </option>
                <option value="Other">Other</option>
              </select>
              <ChevronDownIcon className="chevron" strokeWidth={2.2} />
            </label>

            <button className="auth-button" type="submit" disabled={loading}>
              {loading ? 'Continuing...' : <>Continue <span className="arrow">→</span></>}
            </button>

            {error && (
              <div className="error" role="alert">
                <AlertIcon />
                <span>{error}</span>
              </div>
            )}
          </form>
        ) : (
          <form onSubmit={handleVerifySubmit}>
            <label className="field">
              <LockIcon />
              <input
                type={showCode ? 'text' : 'password'}
                name="verificationCode"
                inputMode="numeric"
                placeholder="Verification Code"
                autoComplete="one-time-code"
                value={verificationCode}
                onChange={(e) => setVerificationCode(e.target.value.trim())}
                autoFocus
                required
              />
              <button
                className="toggle-password"
                type="button"
                aria-label={showCode ? 'Hide verification code' : 'Show verification code'}
                onClick={() => setShowCode(!showCode)}
              >
                {showCode ? <EyeIcon /> : <EyeOffIcon />}
              </button>
            </label>

            <button className="auth-button" type="submit" disabled={loading || !verificationCode}>
              {loading ? 'Verifying...' : <>Verify & Create Account <span className="arrow">→</span></>}
            </button>

            {error && (
              <div className="error" role="alert">
                <AlertIcon />
                <span>{error}</span>
              </div>
            )}

            <div className="register-step-actions">
              <button type="button" className="register-back-btn" onClick={handleStartOver}>
                Use a different email
              </button>
            </div>
          </form>
        )}

        <div className="register-footer">
          <span>Already have an account?</span>
          <Link to="/login">Login</Link>
        </div>
      </main>
    </div>
  );
}

export default RegisterPage;
