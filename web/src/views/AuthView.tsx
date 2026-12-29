import React, { useEffect, useState } from 'react';
import { Check, Eye, EyeOff, Loader2, X } from 'lucide-react';
import { BrandLogo } from '../components/Shared';
import {
  extractFunctionError,
  getWebAuthRedirectUrl,
  INITIAL_URL_INFO,
  isGoogleProviderEnabled,
  isSupabaseConfigured,
  mapAuthError,
  supabase,
} from '../lib/supabase';

interface AuthViewProps {
  onContinueWithoutAccount: () => void;
  onAuthenticated: () => void;
}

export const AuthView: React.FC<AuthViewProps> = ({ onContinueWithoutAccount, onAuthenticated }) => {
  const [isSignUp, setIsSignUp] = useState(false);
  const [forgotMode, setForgotMode] = useState(false);
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [username, setUsername] = useState('');
  const [showPass, setShowPass] = useState(false);
  const [googleEnabled, setGoogleEnabled] = useState(false);
  const [usernameStatus, setUsernameStatus] = useState<'idle' | 'ok' | 'invalid'>('idle');
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState<{ text: string; isError: boolean } | null>(null);

  useEffect(() => {
    isGoogleProviderEnabled().then(setGoogleEnabled);
  }, []);

  useEffect(() => {
    if (INITIAL_URL_INFO.errorDescription) {
      setMessage({ text: mapAuthError(INITIAL_URL_INFO.errorDescription), isError: true });
      const cleanPath = window.location.pathname.replace(/\/index\.html$/i, '');
      window.history.replaceState({}, '', cleanPath || '/');
    }
  }, []);

  // Format-only local check — avoids unauthenticated 401 RPC calls before sign-in
  useEffect(() => {
    if (!isSignUp || forgotMode) {
      setUsernameStatus('idle');
      return;
    }
    const u = username.trim().toLowerCase();
    if (!u) {
      setUsernameStatus('idle');
      return;
    }
    setUsernameStatus(/^[a-z0-9_.]{3,24}$/.test(u) ? 'ok' : 'invalid');
  }, [username, isSignUp, forgotMode]);

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault();
    if (!supabase) {
      setMessage({ text: 'Server is not configured. Continue without an account to save tracks locally.', isError: true });
      return;
    }

    const trimmedEmail = email.trim();
    if (forgotMode) {
      if (!trimmedEmail) {
        setMessage({ text: 'Enter your email address above first.', isError: true });
        return;
      }
      setBusy(true);
      setMessage(null);
      try {
        const { error } = await supabase.auth.resetPasswordForEmail(trimmedEmail, {
          redirectTo: getWebAuthRedirectUrl({ mode: 'recovery' }),
        });
        if (error) throw error;
        setMessage({
          text: 'Password reset link sent. Check your inbox (and Spam) and open the link to set a new password.',
          isError: false,
        });
      } catch (err) {
        setMessage({ text: mapAuthError(err), isError: true });
      } finally {
        setBusy(false);
      }
      return;
    }

    if (isSignUp && (!username.trim() || usernameStatus !== 'ok')) {
      setMessage({ text: 'Username is required (3-24 characters: letters, numbers, _ or .).', isError: true });
      return;
    }

    setBusy(true);
    setMessage(null);
    try {
      if (isSignUp) {
        const { error: fnErr } = await supabase.functions.invoke('register-account', {
          body: {
            email: trimmedEmail,
            password,
            username: username.trim().toLowerCase(),
          },
        });
        if (fnErr) {
          const { code, message: fnMsg } = await extractFunctionError(fnErr);
          const errText = `${code ?? ''} ${fnMsg}`.toLowerCase();
          if (errText.includes('email_exists') || errText.includes('already exists') || errText.includes('already_registered')) {
            const { error: trySignErr } = await supabase.auth.signInWithPassword({
              email: trimmedEmail,
              password,
            });
            if (!trySignErr) {
              onAuthenticated();
              return;
            }
            setIsSignUp(false);
            setMessage({
              text: 'An account with this email already exists. Enter your password or click Forgot password.',
              isError: true,
            });
            return;
          }
          throw new Error(fnMsg || code || String(fnErr?.message ?? 'Could not create account.'));
        }
        const { error: signErr } = await supabase.auth.signInWithPassword({
          email: trimmedEmail,
          password,
        });
        if (signErr) throw signErr;
      } else {
        const isEmail = trimmedEmail.includes('@') && !trimmedEmail.startsWith('@');
        if (isEmail) {
          const { error } = await supabase.auth.signInWithPassword({
            email: trimmedEmail,
            password,
          });
          if (error) throw error;
        } else {
          const { data, error: fnErr } = await supabase.functions.invoke('login-account', {
            body: {
              identifier: trimmedEmail,
              password,
            },
          });
          if (fnErr) {
            const { code, message: fnMsg } = await extractFunctionError(fnErr);
            throw new Error(fnMsg || code || 'Incorrect email/username or password.');
          }
          if (!data?.access_token || !data?.refresh_token) {
            throw new Error('Incorrect email/username or password.');
          }
          const { error: sessErr } = await supabase.auth.setSession({
            access_token: data.access_token,
            refresh_token: data.refresh_token,
          });
          if (sessErr) throw sessErr;
        }
      }
      onAuthenticated();
    } catch (err) {
      setMessage({ text: mapAuthError(err), isError: true });
    } finally {
      setBusy(false);
    }
  }

  async function handleEmailLink() {
    if (!supabase) return;
    const trimmedEmail = email.trim();
    if (!trimmedEmail || !trimmedEmail.includes('@') || trimmedEmail.startsWith('@')) {
      setMessage({ text: 'Enter your email address above first to receive a sign-in link.', isError: true });
      return;
    }
    setBusy(true);
    setMessage(null);
    try {
      const { error } = await supabase.auth.signInWithOtp({
        email: trimmedEmail,
        options: { emailRedirectTo: getWebAuthRedirectUrl() },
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
        options: { redirectTo: getWebAuthRedirectUrl() },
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
            <span className="brand-wordmark">Unda</span>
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
        {forgotMode ? (
          <>
            <div className="col" style={{ gap: 4 }}>
              <span className="mono-label tertiary">ACCOUNT RECOVERY</span>
              <h3 className="modal-title" style={{ fontSize: 19 }}>Reset password</h3>
              <p className="small muted" style={{ margin: 0, lineHeight: 1.5 }}>
                We will send a reset link to your email so you can set a new password.
              </p>
            </div>

            <form onSubmit={handleSubmit} className="col" style={{ gap: 12 }}>
              <div>
                <label className="label-txt" htmlFor="auth-email">{isSignUp ? 'Email' : 'Email or username'}</label>
                <input
                  id="auth-email"
                  className="input"
                  type={isSignUp ? 'email' : 'text'}
                  required
                  autoComplete={isSignUp ? 'email' : 'username'}
                  value={email}
                  onChange={(e) => setEmail(e.target.value)}
                />
              </div>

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
                disabled={busy || !isSupabaseConfigured || !email.trim()}
              >
                {busy && <Loader2 size={15} className="spin" />}
                Send password reset link
              </button>
            </form>

            <button
              type="button"
              className="btn btn-ghost btn-full small"
              onClick={() => { setForgotMode(false); setMessage(null); }}
            >
              Back to sign in
            </button>
          </>
        ) : (
          <>
            <div className="segmented" role="tablist" aria-label="Authentication mode">
              <button
                type="button"
                role="tab"
                aria-selected={!isSignUp}
                className={!isSignUp ? 'active' : ''}
                onClick={() => { setIsSignUp(false); setMessage(null); }}
              >
                Sign in
              </button>
              <button
                type="button"
                role="tab"
                aria-selected={isSignUp}
                className={isSignUp ? 'active' : ''}
                onClick={() => { setIsSignUp(true); setMessage(null); }}
              >
                Create account
              </button>
            </div>

            <form onSubmit={handleSubmit} className="col" style={{ gap: 11 }}>
              <div>
                <label className="label-txt" htmlFor="auth-email">{isSignUp ? 'Email' : 'Email or username'}</label>
                <input
                  id="auth-email"
                  className="input"
                  type={isSignUp ? 'email' : 'text'}
                  required
                  autoComplete={isSignUp ? 'email' : 'username'}
                  value={email}
                  onChange={(e) => setEmail(e.target.value)}
                />
              </div>

              <div>
                <div className="row-between" style={{ marginBottom: 5 }}>
                  <label className="label-txt" htmlFor="auth-pass" style={{ marginBottom: 0 }}>
                    {isSignUp ? 'Password (min. 6 characters)' : 'Password'}
                  </label>
                  {!isSignUp && (
                    <button
                      type="button"
                      className="btn-ghost"
                      style={{
                        border: 'none',
                        padding: 0,
                        fontSize: 12,
                        fontWeight: 500,
                        color: 'var(--primary)',
                        cursor: 'pointer',
                        background: 'transparent',
                      }}
                      onClick={() => { setForgotMode(true); setMessage(null); }}
                    >
                      Forgot password?
                    </button>
                  )}
                </div>
                <div className="input-wrap">
                  <input
                    id="auth-pass"
                    className="input with-right"
                    type={showPass ? 'text' : 'password'}
                    required
                    minLength={isSignUp ? 6 : 1}
                    autoComplete={isSignUp ? 'new-password' : 'current-password'}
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
                  <label className="label-txt" htmlFor="auth-username">Username</label>
                  <input
                    id="auth-username"
                    className="input font-mono"
                    type="text"
                    required
                    autoComplete="username"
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
                  || (isSignUp ? password.length < 6 : !password)
                  || (isSignUp && usernameStatus !== 'ok')
                }
              >
                {busy && <Loader2 size={15} className="spin" />}
                {isSignUp ? 'Create account & continue' : 'Sign in'}
              </button>
            </form>

            <div className="divider-row">or</div>

            <button
              type="button"
              className="btn btn-secondary btn-full"
              style={{ color: 'var(--text-muted)' }}
              disabled={busy || !googleEnabled}
              onClick={handleGoogle}
              title={googleEnabled ? 'Sign in with Google' : 'Google Sign-In coming soon'}
            >
              <span
                style={{
                  width: 17,
                  height: 17,
                  borderRadius: 4,
                  background: 'var(--surface-highest)',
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

            <button
              type="button"
              className="btn btn-ghost btn-full small"
              disabled={busy || !isSupabaseConfigured}
              onClick={handleEmailLink}
            >
              Email me a sign-in link
            </button>
          </>
        )}
      </div>

      <button type="button" className="btn btn-outline btn-full" onClick={onContinueWithoutAccount}>
        Continue without an account
      </button>
    </div>
  );
};
