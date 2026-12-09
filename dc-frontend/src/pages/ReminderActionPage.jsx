import { useEffect, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { CheckCircle2, Clock, AlertCircle } from 'lucide-react';
import { executeEmailReminderDone, executeEmailReminderSnooze } from '../services/api';

export default function ReminderActionPage() {
  const [params] = useSearchParams();
  const token = params.get('token') || '';
  const action = params.get('action') || 'done';
  const minutes = Number(params.get('minutes') || 10);

  const [state, setState] = useState({ status: 'loading', title: '', message: '' });

  useEffect(() => {
    let cancelled = false;
    async function run() {
      if (!token) {
        setState({
          status: 'error',
          title: 'Missing reminder link token',
          message: 'This reminder link is incomplete or invalid.',
        });
        return;
      }
      try {
        const res =
          action === 'snooze'
            ? await executeEmailReminderSnooze(token, minutes)
            : await executeEmailReminderDone(token);
        if (!cancelled) {
          setState({
            status: 'success',
            title: res?.title || (action === 'snooze' ? 'Reminder snoozed' : 'Reminder marked done'),
            message: res?.message || 'Your reminder has been updated.',
          });
        }
      } catch (err) {
        if (!cancelled) {
          setState({
            status: 'error',
            title: 'Could not update reminder',
            message: err?.message || 'This link may have expired or is invalid.',
          });
        }
      }
    }
    run();
    return () => {
      cancelled = true;
    };
  }, [token, action, minutes]);

  return (
    <main
      style={{
        minHeight: '100dvh',
        display: 'flex',
        alignItems: 'center',
        justifyContent: 'center',
        padding: 16,
        background: 'var(--bg-canvas, #f8fafc)',
      }}
    >
      <section
        className="dc-card"
        style={{
          width: 'min(100%, 440px)',
          padding: 28,
          display: 'flex',
          flexDirection: 'column',
          gap: 14,
          boxSizing: 'border-box',
        }}
      >
        <div
          style={{
            fontSize: 13,
            fontWeight: 700,
            letterSpacing: '-0.02em',
            color: 'var(--text-primary)',
          }}
        >
          D-Office
        </div>

        {state.status === 'loading' && (
          <>
            <div style={{ display: 'flex', alignItems: 'center', gap: 10, color: 'var(--text-secondary)' }}>
              <Clock size={22} />
              <strong>Updating reminder...</strong>
            </div>
            <p style={{ margin: 0, color: 'var(--text-muted)', fontSize: 14 }}>
              Please wait while we apply this action safely.
            </p>
          </>
        )}

        {state.status === 'success' && (
          <>
            <div style={{ display: 'flex', alignItems: 'center', gap: 10, color: '#047857' }}>
              <CheckCircle2 size={24} />
              <h1 style={{ margin: 0, fontSize: 20, color: 'var(--text-primary)' }}>{state.title}</h1>
            </div>
            <p style={{ margin: 0, color: 'var(--text-secondary)', fontSize: 14, lineHeight: 1.6 }}>
              {state.message}
            </p>
            <div style={{ marginTop: 6 }}>
              <Link
                to="/reminders"
                className="dc-btn-primary"
                style={{
                  display: 'inline-flex',
                  alignItems: 'center',
                  justifyContent: 'center',
                  textDecoration: 'none',
                  minHeight: 44,
                }}
              >
                Open D-Office
              </Link>
            </div>
          </>
        )}

        {state.status === 'error' && (
          <>
            <div style={{ display: 'flex', alignItems: 'center', gap: 10, color: '#dc2626' }}>
              <AlertCircle size={24} />
              <h1 style={{ margin: 0, fontSize: 20, color: 'var(--text-primary)' }}>{state.title}</h1>
            </div>
            <p style={{ margin: 0, color: 'var(--text-secondary)', fontSize: 14, lineHeight: 1.6 }}>
              {state.message}
            </p>
            <div style={{ marginTop: 6 }}>
              <Link
                to="/reminders"
                className="dc-btn-primary"
                style={{
                  display: 'inline-flex',
                  alignItems: 'center',
                  justifyContent: 'center',
                  textDecoration: 'none',
                  minHeight: 44,
                }}
              >
                Open D-Office
              </Link>
            </div>
          </>
        )}
      </section>
    </main>
  );
}
