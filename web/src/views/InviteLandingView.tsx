import React, { useState } from 'react';
import { Check, Download, Loader2, UserPlus } from 'lucide-react';
import { BrandLogo } from '../components/Shared';
import { mapAuthError, supabase } from '../lib/supabase';

interface InviteLandingViewProps {
  code: string;
  isAuthenticated: boolean;
  isDemo: boolean;
  onDismiss: () => void;
  onGoToAuth: () => void;
  onAccepted: () => void;
}

export const InviteLandingView: React.FC<InviteLandingViewProps> = ({
  code,
  isAuthenticated,
  isDemo,
  onDismiss,
  onGoToAuth,
  onAccepted,
}) => {
  const [busy, setBusy] = useState(false);
  const [status, setStatus] = useState<{ text: string; isError: boolean } | null>(null);

  async function acceptInvite() {
    if (isDemo || !supabase) {
      setStatus({ text: `Demo invite "${code}" accepted.`, isError: false });
      window.setTimeout(onAccepted, 900);
      return;
    }
    setBusy(true);
    setStatus(null);
    try {
      const { error } = await supabase.rpc('redeem_invite_link', { p_code: code });
      if (error) throw error;
      setStatus({ text: 'Invite accepted. You are now friends.', isError: false });
      window.setTimeout(onAccepted, 900);
    } catch (err) {
      setStatus({ text: mapAuthError(err), isError: true });
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="content auth-content view-transition">
      <div className="card" style={{ padding: 24, gap: 16, textAlign: 'center', alignItems: 'center' }}>
        <BrandLogo size={46} />
        <span className="badge accent">FRIEND INVITE</span>
        <div className="col" style={{ gap: 6 }}>
          <h2 className="display-title" style={{ fontSize: 22 }}>
            You were invited to Unda
          </h2>
          <p className="small muted" style={{ margin: 0, lineHeight: 1.55 }}>
            Accept to see what your friends are playing in real time across Spotify, YT Music, Apple Music, or Deezer.
          </p>
        </div>

        <div className="col" style={{ gap: 6, width: '100%', alignItems: 'center' }}>
          <span className="mono-label tertiary">INVITE CODE</span>
          <div className="invite-code-box">{code}</div>
        </div>

        {status && (
          <div
            className={`card ${status.isError ? 'card-error' : 'card-accent'}`}
            style={{ width: '100%', padding: 10, borderRadius: 'var(--radius-control)' }}
          >
            <span
              className="small row"
              style={{
                justifyContent: 'center',
                gap: 6,
                color: status.isError ? 'var(--error)' : 'var(--text)',
              }}
            >
              {!status.isError && <Check size={14} color="var(--primary)" />}
              {status.text}
            </span>
          </div>
        )}

        <div className="col" style={{ gap: 8, width: '100%' }}>
          {isAuthenticated || isDemo ? (
            <button type="button" className="btn btn-primary btn-full" disabled={busy} onClick={acceptInvite}>
              {busy ? <Loader2 size={15} className="spin" /> : <UserPlus size={15} />}
              Accept invite
            </button>
          ) : (
            <button type="button" className="btn btn-primary btn-full" onClick={onGoToAuth}>
              Sign in / Create account
            </button>
          )}

          <a
            href={`unda://invite/${encodeURIComponent(code)}`}
            className="btn btn-secondary btn-full"
          >
            Open in Android app
          </a>

          <a
            href="https://github.com/VICHiNG16/unda/releases/latest"
            target="_blank"
            rel="noreferrer"
            className="btn btn-outline btn-full"
          >
            <Download size={15} />
            Download Android app (APK)
          </a>
        </div>

        <button type="button" className="btn btn-ghost small" onClick={onDismiss}>
          Go to app
        </button>
      </div>
    </div>
  );
};
