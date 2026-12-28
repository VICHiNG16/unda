import React, { useEffect, useState } from 'react';
import { Check, ChevronDown, ChevronUp, Eye, EyeOff, Loader2, X } from 'lucide-react';
import { BrandLogo } from '../components/Shared';
import { isGoogleProviderEnabled, isSupabaseConfigured, mapAuthError, supabase } from '../lib/supabase';

interface AuthViewProps {
  onEnterDemo: () => void;
  onAuthenticated: () => void;
}

export const AuthView: React.FC<AuthViewProps> = ({ onEnterDemo, onAuthenticated }) => {
  const [isSignUp, setIsSignUp] = useState(true);
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [username, setUsername] = useState('');
  const [showPass, setShowPass] = useState(false);
  const [showMagic, setShowMagic] = useState(false);
  const [magicEmail, setMagicEmail] = useState('');
  const [googleEnabled, setGoogleEnabled] = useState(false);
  const [usernameStatus, setUsernameStatus] = useState<'idle' | 'ok' | 'invalid'>('idle');
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState<{ text: string; isError: boolean } | null>(null);

  useEffect(() => {
    isGoogleProviderEnabled().then(setGoogleEnabled);
  }, []);

  // Format-only local check — avoids unauthenticated 401 RPC calls before sign-in
  useEffect(() => {
    if (!isSignUp) {
      setUsernameStatus('idle');
      return;
    }
    const u = username.trim().toLowerCase();
    if (!u) {
      setUsernameStatus('idle');
      return;
    }
    setUsernameStatus(/^[a-z0-9_.]{3,24}$/.test(u) ? 'ok' : 'invalid');
  }, [username, isSignUp]);

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault();
    if (!supabase) {
      setMessage({ text: 'Supabase server is not configured. Use demo mode.', isError: true });
      return;
    }
    if (isSignUp && usernameStatus === 'invalid') {
      setMessage({ text: 'Invalid username (3-24 characters: letters, numbers, _ or .).', isError: true });
      return;
    }

    setBusy(true);
    setMessage(null);
    const trimmedEmail = email.trim();
    try {
      if (isSignUp) {
        const { error: fnErr } = await supabase.functions.invoke('register-account', {
          body: {
            email: trimmedEmail,
            password,
            ...(username.trim() ? { username: username.trim().toLowerCase() } : {}),
          },
        });
        if (fnErr) throw fnErr;
        const { error: signErr } = await supabase.auth.signInWithPassword({
          email: trimmedEmail,
          password,
        });
        if (signErr) throw signErr;
      } else {
        const { error } = await supabase.auth.signInWithPassword({
          email: trimmedEmail,
          password,
        });
        if (error) throw error;
      }
      onAuthenticated();
    } catch (err) {
      setMessage({ text: mapAuthError(err), isError: true });
    } finally {
      setBusy(false);
    }
  }

  async function handleMagicLink() {
    if (!supabase || !magicEmail.trim()) return;
    setBusy(true);
    setMessage(null);
    try {
      const { error } = await supabase.auth.signInWithOtp({
        email: magicEmail.trim(),
        options: { emailRedirectTo: window.location.origin },
      });
      if (error) throw error;
      setMessage({ text: 'Sign-in link sent. Check your inbox and spam folder.', isError: false });
    } catch (err) {
      setMessage({ text: mapAuthError(err), isError: true });
    } finally {
      setBusy(false);
    }
  }

  async function handleGoogle() {
    if (!supabase) return;
    setBusy(true);
    setMessage(null);
    try {
      const { error } = await supabase.auth.signInWithOAuth({
        provider: 'google',
        options: { redirectTo: window.location.origin },
      });
      if (error) throw error;
    } catch (err) {
      setMessage({ text: mapAuthError(err), isError: true });
      setBusy(false);
    }
  }

  return (
    <div className="content auth-content view-transition">
      <div className="col" style={{ gap: 12 }}>
        <div className="brand-mark">
          <BrandLogo size={38} />
          <div className="col" style={{ gap: 2 }}>
            <span className="brand-wordmark">Undertone</span>
            <span className="mono-label tertiary">MUSIC PRESENCE · WEB</span>
          </div>
        </div>
        <h2 className="display-title" style={{ marginTop: 4 }}>
          See what your friends are playing, across every platform.
        </h2>
        <p className="small muted" style={{ margin: 0, lineHeight: 1.55 }}>
          Open source (GPL-3.0), zero ads. Spotify, YouTube Music, Apple Music, Deezer, and local players.
        </p>
      </div>

      <div className="card" style={{ gap: 14 }}>
        <div className="segmented" role="tablist" aria-label="Authentication mode">
          <button
            type="button"
            role="tab"
            aria-selected={isSignUp}
            className={isSignUp ? 'active' : ''}
            onClick={() => { setIsSignUp(true); setMessage(null); }}
          >
            Sign up
          </button>
          <button
            type="button"
            role="tab"
            aria-selected={!isSignUp}
            className={!isSignUp ? 'active' : ''}
            onClick={() => { setIsSignUp(false); setMessage(null); }}
          >
            Sign in
          </button>
        </div>

        <form onSubmit={handleSubmit} className="col" style={{ gap: 11 }}>
          <div>
            <label className="label-txt" htmlFor="auth-email">Email</label>
            <input
              id="auth-email"
              className="input"
              type="email"
              required
              autoComplete="email"
              placeholder="you@example.com"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
            />
          </div>

          <div>
            <label className="label-txt" htmlFor="auth-pass">Password (min. 6 characters)</label>
            <div className="input-wrap">
              <input
                id="auth-pass"
                className="input with-right"
                type={showPass ? 'text' : 'password'}
                required
                minLength={6}
                autoComplete={isSignUp ? 'new-password' : 'current-password'}
                placeholder="At least 6 characters"
                value={password}
                onChange={(e) => setPassword(e.target.value)}
              />
              <button
                type="button"
                className="icon-btn input-icon-right"
                onClick={() => setShowPass((v) => !v)}
                aria-label={showPass ? 'Hide password' : 'Show password'}
              >
                {showPass ? <EyeOff size={16} /> : <Eye size={16} />}
              </button>
            </div>
          </div>

          {isSignUp && (
            <div>
              <label className="label-txt" htmlFor="auth-username">Username (optional)</label>
              <input
                id="auth-username"
                className="input font-mono"
                type="text"
                autoComplete="username"
                placeholder="alex_music"
                value={username}
                onChange={(e) => setUsername(e.target.value)}
              />
              {usernameStatus !== 'idle' && (
                <div
                  className="mono-meta row"
                  style={{
                    marginTop: 5,
                    gap: 5,
                    fontSize: 10.5,
                    color: usernameStatus === 'ok' ? 'var(--text-muted)' : 'var(--error)',
                  }}
                >
                  {usernameStatus === 'ok' ? <Check size={12} color="var(--primary)" /> : <X size={12} />}
                  <span>
                    {usernameStatus === 'ok'
                      ? `@${username.trim().toLowerCase()} — valid format`
                      : '3-24 characters (letters, numbers, _ or .)'}
                  </span>
                </div>
              )}
            </div>
          )}

          {message && (
            <div
              className={`card ${message.isError ? 'card-error' : 'card-accent'}`}
              style={{ padding: 10, borderRadius: 'var(--radius-control)' }}
            >
              <span className="small" style={{ color: message.isError ? 'var(--error)' : 'var(--text)' }}>
                {message.text}
              </span>
            </div>
          )}

          <button
            type="submit"
            className="btn btn-primary btn-full"
            disabled={
              busy
              || !isSupabaseConfigured
              || !email.trim()
              || password.length < 6
              || (isSignUp && usernameStatus === 'invalid')
            }
          >
            {busy && <Loader2 size={15} className="spin" />}
            {isSignUp ? 'Create account & continue' : 'Sign in'}
          </button>
        </form>

        <button
          type="button"
          className="btn btn-ghost btn-full small"
          onClick={() => setShowMagic((v) => !v)}
        >
          Sign in with email link
          {showMagic ? <ChevronUp size={15} /> : <ChevronDown size={15} />}
        </button>

        {showMagic && (
          <div className="col" style={{ gap: 8, paddingTop: 2 }}>
            <input
              className="input"
              type="email"
              placeholder="Email for sign-in link"
              value={magicEmail}
              onChange={(e) => setMagicEmail(e.target.value)}
            />
            <button
              type="button"
              className="btn btn-outline btn-full"
              disabled={busy || !magicEmail.trim()}
              onClick={handleMagicLink}
            >
              Send email link
            </button>
            <span className="tiny tertiary">
              Free tier allows roughly 2 emails/hour. Email and password work instantly.
            </span>
          </div>
        )}

        <div className="divider-row">or</div>

        <button
          type="button"
          className="btn btn-ghost btn-full"
          style={{ borderColor: 'var(--hairline)', color: 'var(--text-muted)' }}
          disabled={busy || !googleEnabled}
          onClick={handleGoogle}
          title={googleEnabled ? 'Sign in with Google' : 'Google Sign-In coming soon'}
        >
          <span
            style={{
              width: 17,
              height: 17,
              borderRadius: 4,
              border: '1px solid var(--hairline-strong)',
              background: 'var(--surface-high)',
              color: 'var(--text)',
              fontSize: 10,
              fontFamily: 'var(--font-mono)',
              fontWeight: 700,
              display: 'grid',
              placeItems: 'center',
            }}
          >
            G
          </span>
          {googleEnabled ? 'Continue with Google' : 'Google Sign-In (coming soon)'}
        </button>
      </div>

      <button type="button" className="btn btn-outline btn-full" onClick={onEnterDemo}>
        Explore demo mode (live Deezer previews)
      </button>
    </div>
  );
};
