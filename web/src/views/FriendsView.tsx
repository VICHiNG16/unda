import React, { useEffect, useState } from 'react';
import {
  Check,
  Copy,
  Loader2,
  MessageCircle,
  Pause,
  QrCode,
  Search,
  Share2,
  UserPlus,
  X,
} from 'lucide-react';
import { LiveSignalBars, QrCodeBox } from '../components/Shared';
import { FeedItem, FriendRequestItem, FriendSummary } from '../types';

interface FriendsViewProps {
  isSignedIn: boolean;
  friends: FriendSummary[];
  requests: FriendRequestItem[];
  feedItems: FeedItem[];
  onSearchUsers: (query: string) => Promise<FriendSummary[]>;
  onSendRequest: (username: string) => Promise<void>;
  onRespondRequest: (userId: string, accept: boolean) => Promise<void>;
  onCreateInviteLink: () => Promise<string>;
  onRedeemInviteCode: (code: string) => Promise<void>;
  onOpenProfile: (userId: string) => void;
  onMessageFriend: (userId: string) => void;
  onOpenAuth: () => void;
  onNotify: (text: string, isError?: boolean) => void;
  embedded?: boolean;
  initialLoading?: boolean;
  externalInviteTick?: number;
}

export const FriendsView: React.FC<FriendsViewProps> = ({
  isSignedIn,
  friends,
  requests,
  feedItems,
  onSearchUsers,
  onSendRequest,
  onRespondRequest,
  onCreateInviteLink,
  onRedeemInviteCode,
  onOpenProfile,
  onMessageFriend,
  onOpenAuth,
  onNotify,
  embedded = false,
  initialLoading = false,
  externalInviteTick = 0,
}) => {
  const [query, setQuery] = useState('');
  const [searching, setSearching] = useState(false);
  const [results, setResults] = useState<FriendSummary[]>([]);

  const [inviteOpen, setInviteOpen] = useState(false);
  const [inviteTab, setInviteTab] = useState<'send' | 'redeem'>('send');
  const [inviteUrl, setInviteUrl] = useState<string | null>(null);
  const [inviteLoading, setInviteLoading] = useState(false);
  const [copied, setCopied] = useState(false);
  const [codeInput, setCodeInput] = useState('');
  const [redeemBusy, setRedeemBusy] = useState(false);

  useEffect(() => {
    if (externalInviteTick > 0) {
      setInviteTab('send');
      setCopied(false);
      setCodeInput('');
      setInviteOpen(true);
      if (!inviteUrl && !inviteLoading) {
        setInviteLoading(true);
        onCreateInviteLink()
          .then((url) => setInviteUrl(url))
          .catch((err) => onNotify(String((err as Error)?.message ?? err), true))
          .finally(() => setInviteLoading(false));
      }
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [externalInviteTick]);

  useEffect(() => {
    if (!isSignedIn) return;
    const q = query.trim();
    if (q.length < 2) {
      setResults([]);
      setSearching(false);
      return;
    }
    setSearching(true);
    const timer = window.setTimeout(async () => {
      try {
        const res = await onSearchUsers(q);
        setResults(res);
      } catch {
        setResults([]);
      } finally {
        setSearching(false);
      }
    }, 250);
    return () => window.clearTimeout(timer);
  }, [query, onSearchUsers, isSignedIn]);

  if (!isSignedIn) {
    return (
      <>
        <header className="top-bar">
          <div>
            <h1>Friends</h1>
            <div className="top-bar-sub muted">sign in to connect</div>
          </div>
        </header>

        <main className="content">
          <div className="card" style={{ padding: 22, gap: 12 }}>
            <span className="mono-label tertiary">CIRCLE</span>
            <div className="col" style={{ gap: 6 }}>
              <h2 className="modal-title" style={{ fontSize: 19 }}>
                Build your listening circle
              </h2>
              <p className="small muted" style={{ margin: 0, lineHeight: 1.55 }}>
                Create an account or sign in to add friends by @username, share QR invite links, and see when someone is listening live.
              </p>
            </div>
            <button type="button" className="btn btn-primary btn-full" onClick={onOpenAuth}>
              Sign in or create account
            </button>
          </div>
        </main>
      </>
    );
  }

  const friendIds = new Set(friends.map((f) => f.userId));
  const requestIds = new Set(requests.map((r) => r.userId));
  const incoming = requests.filter((r) => r.incoming);
  const outgoing = requests.filter((r) => !r.incoming);
  const feedByUser = new Map(feedItems.map((i) => [i.userId, i]));
  const liveCount = friends.filter((f) => feedByUser.get(f.userId)?.displayStatus === 'LISTENING_NOW').length;

  async function ensureInviteLink() {
    if (inviteUrl || inviteLoading) return;
    setInviteLoading(true);
    try {
      const url = await onCreateInviteLink();
      setInviteUrl(url);
    } catch (err) {
      onNotify(String((err as Error)?.message ?? err), true);
    } finally {
      setInviteLoading(false);
    }
  }

  function openInviteModal(initialTab: 'send' | 'redeem' = 'send') {
    setInviteTab(initialTab);
    setCopied(false);
    setCodeInput('');
    setInviteOpen(true);
    if (initialTab === 'send') {
      ensureInviteLink();
    }
  }

  async function copyLink() {
    if (!inviteUrl) return;
    try {
      await navigator.clipboard.writeText(inviteUrl);
    } catch {
      // Fallback ignored
    }
    setCopied(true);
    onNotify('Invite link copied to clipboard.');
    window.setTimeout(() => setCopied(false), 2000);
  }

  const bodyContent = (
    <>
      <div className="input-wrap">
        <span className="input-icon-left"><Search size={15} /></span>
        <input
          className="input pill with-left with-right"
          placeholder="Search by name or @username..."
          aria-label="Search users"
          value={query}
          onChange={(e) => setQuery(e.target.value)}
        />
        {query && (
          <button
            type="button"
            className="icon-btn sm input-icon-right"
            aria-label="Clear search"
            onClick={() => setQuery('')}
          >
            <X size={15} />
          </button>
        )}
      </div>

      {query.trim().length >= 2 && (
          <>
            <div className="section-label muted">
              {searching ? 'SEARCHING...' : `RESULTS · ${results.length}`}
            </div>
            {!searching && results.length === 0 ? (
              <div className="card" style={{ padding: 14 }}>
                <span className="small muted">No users found for "{query.trim()}".</span>
              </div>
            ) : (
              results.map((u) => {
                const isFriend = friendIds.has(u.userId);
                const hasReq = requestIds.has(u.userId);
                return (
                  <div
                    key={u.userId}
                    className="card card-clickable"
                    onClick={() => onOpenProfile(u.userId)}
                  >
                    <div className="row-between">
                      <div className="row flex-1">
                        <div className={`avatar ${isFriend ? 'primary' : ''}`}>
                          {(u.displayName || u.username).slice(0, 1).toUpperCase()}
                        </div>
                        <div className="col flex-1">
                          <span className="semibold truncate">{u.displayName || u.username}</span>
                          <span className="mono-meta muted truncate">@{u.username}</span>
                        </div>
                      </div>
                      {isFriend ? (
                        <span className="badge accent">
                          <Check size={10} />
                          IN CIRCLE
                        </span>
                      ) : hasReq ? (
                        <span className="badge">PENDING</span>
                      ) : (
                        <button
                          type="button"
                          className="icon-btn surface"
                          style={{ color: 'var(--primary)' }}
                          aria-label={`Add @${u.username}`}
                          onClick={(e) => {
                            e.stopPropagation();
                            onSendRequest(u.username);
                          }}
                        >
                          <UserPlus size={16} />
                        </button>
                      )}
                    </div>
                  </div>
                );
              })
            )}
          </>
        )}

        {incoming.length > 0 && (
          <>
            <div className="section-label live">INCOMING REQUESTS · {incoming.length}</div>
            {incoming.map((req) => (
              <div key={req.userId} className="card">
                <div className="row-between" style={{ flexWrap: 'wrap' }}>
                  <div className="row flex-1">
                    <div className="avatar primary">
                      {(req.displayName || req.username).slice(0, 1).toUpperCase()}
                    </div>
                    <div className="col flex-1">
                      <span className="semibold truncate">{req.displayName || req.username}</span>
                      <span className="mono-meta muted truncate">@{req.username}</span>
                    </div>
                  </div>
                  <div className="row" style={{ gap: 6 }}>
                    <button
                      type="button"
                      className="btn btn-primary btn-sm"
                      onClick={() => onRespondRequest(req.userId, true)}
                    >
                      Accept
                    </button>
                    <button
                      type="button"
                      className="btn btn-outline btn-sm"
                      onClick={() => onRespondRequest(req.userId, false)}
                    >
                      Decline
                    </button>
                  </div>
                </div>
              </div>
            ))}
          </>
        )}

        {outgoing.length > 0 && (
          <>
            <div className="section-label muted">SENT REQUESTS · {outgoing.length}</div>
            {outgoing.map((req) => (
              <div key={req.userId} className="card">
                <div className="row-between">
                  <div className="row flex-1">
                    <div className="avatar">
                      {(req.displayName || req.username).slice(0, 1).toUpperCase()}
                    </div>
                    <div className="col flex-1">
                      <span className="semibold truncate">{req.displayName || req.username}</span>
                      <span className="mono-meta muted truncate">@{req.username} · pending</span>
                    </div>
                  </div>
                  <button
                    type="button"
                    className="btn btn-ghost btn-sm"
                    onClick={() => onRespondRequest(req.userId, false)}
                  >
                    Cancel
                  </button>
                </div>
              </div>
            ))}
          </>
        )}

        <div className="section-label muted">CIRCLE · {friends.length}</div>
        {initialLoading && friends.length === 0 ? (
          <div className="card" style={{ padding: 20, flexDirection: 'row', alignItems: 'center', gap: 10 }}>
            <Loader2 size={16} className="spin" color="var(--primary)" />
            <span className="small muted">Loading your circle...</span>
          </div>
        ) : friends.length === 0 ? (
          <div className="card" style={{ padding: 20, gap: 12 }}>
            <div className="col" style={{ gap: 4 }}>
              <div className="bold">No friends added yet</div>
              <div className="small muted" style={{ lineHeight: 1.5 }}>
                Search by name or username above, or use Invite to share a QR code or redeem one.
              </div>
            </div>
            <button type="button" className="btn btn-primary btn-full" onClick={() => openInviteModal('send')}>
              <QrCode size={15} />
              Open invite
            </button>
          </div>
        ) : (
          friends.map((f) => {
            const presence = feedByUser.get(f.userId);
            const isLive = presence?.displayStatus === 'LISTENING_NOW';
            const isPaused = presence?.displayStatus === 'PAUSED';
            return (
              <div
                key={f.userId}
                className="card card-clickable"
                onClick={() => onOpenProfile(f.userId)}
              >
                <div className="row" style={{ gap: 12 }}>
                  <div className={`avatar ${isLive ? 'live' : isPaused ? 'paused' : 'primary'}`}>
                    {(f.displayName || f.username).slice(0, 1).toUpperCase()}
                  </div>
                  <div className="col flex-1" style={{ gap: 4 }}>
                    <div className="row-between" style={{ gap: 8 }}>
                      <div className="row flex-1" style={{ gap: 7 }}>
                        <span className="semibold truncate">{f.displayName || f.username}</span>
                        <span className="mono-meta tertiary truncate">@{f.username}</span>
                      </div>
                      {isLive && (
                        <span className="badge accent">
                          <LiveSignalBars animating color="var(--primary)" height={8} />
                          LIVE
                        </span>
                      )}
                      {isPaused && (
                        <span className="badge warn">
                          <Pause size={9} strokeWidth={2.5} />
                          PAUSED
                        </span>
                      )}
                    </div>
                    {presence ? (
                      <div
                        className="small truncate"
                        style={{
                          fontSize: 12.5,
                          color: isLive ? 'var(--primary)' : isPaused ? 'var(--warning)' : 'var(--text-muted)',
                        }}
                      >
                        {presence.track.title} — {presence.track.artist}
                      </div>
                    ) : (
                      <div className="tiny tertiary">No recent activity</div>
                    )}
                  </div>
                  <button
                    type="button"
                    className="icon-btn sm surface"
                    aria-label={`Message ${f.displayName || f.username}`}
                    title="Message"
                    onClick={(e) => {
                      e.stopPropagation();
                      onMessageFriend(f.userId);
                    }}
                  >
                    <MessageCircle size={15} />
                  </button>
                </div>
              </div>
            );
          })
        )}
    </>
  );

  return (
    <>
      {embedded ? (
        bodyContent
      ) : (
        <>
          <header className="top-bar">
            <div>
              <h1>Friends</h1>
              <div className="top-bar-sub muted">
                <span className="tnum">{friends.length}</span> in circle
                {liveCount > 0 && (
                  <>
                    <span>·</span>
                    <span style={{ color: 'var(--primary)' }}>{liveCount} live</span>
                  </>
                )}
              </div>
            </div>
            <div className="top-actions">
              <button
                type="button"
                className="btn btn-sage-soft btn-sm"
                onClick={() => openInviteModal('send')}
              >
                <QrCode size={14} />
                Invite
              </button>
            </div>
          </header>
          <main className="content">{bodyContent}</main>
        </>
      )}

      {inviteOpen && (
        <div className="modal-backdrop" onClick={() => setInviteOpen(false)}>
          <div className="modal-card" role="dialog" aria-modal="true" onClick={(e) => e.stopPropagation()}>
            <div className="row-between">
              <div className="col" style={{ gap: 2 }}>
                <span className="mono-label tertiary">CONNECT</span>
                <h3 className="modal-title">Invite</h3>
              </div>
              <button
                type="button"
                className="icon-btn surface"
                aria-label="Close"
                onClick={() => setInviteOpen(false)}
              >
                <X size={16} />
              </button>
            </div>

            <div className="segmented" role="tablist" aria-label="Invite mode">
              <button
                type="button"
                role="tab"
                aria-selected={inviteTab === 'send'}
                className={inviteTab === 'send' ? 'active' : ''}
                onClick={() => {
                  setInviteTab('send');
                  ensureInviteLink();
                }}
              >
                Share
              </button>
              <button
                type="button"
                role="tab"
                aria-selected={inviteTab === 'redeem'}
                className={inviteTab === 'redeem' ? 'active' : ''}
                onClick={() => setInviteTab('redeem')}
              >
                Redeem code
              </button>
            </div>

            {inviteTab === 'send' ? (
              <div className="col" style={{ gap: 12, textAlign: 'center' }}>
                {inviteLoading || !inviteUrl ? (
                  <div style={{ padding: '44px 0', display: 'grid', placeItems: 'center' }}>
                    <Loader2 size={22} className="spin" color="var(--text-muted)" />
                  </div>
                ) : (
                  <>
                    <QrCodeBox content={inviteUrl} label="SCAN TO CONNECT" />
                    <div
                      className="mono-meta muted"
                      style={{
                        wordBreak: 'break-all',
                        padding: '8px 12px',
                        borderRadius: 'var(--radius-control)',
                        background: 'var(--bg)',
                      }}
                    >
                      {inviteUrl}
                    </div>
                    <div className="row" style={{ gap: 8 }}>
                      <button type="button" className="btn btn-primary flex-1" onClick={copyLink}>
                        {copied ? <Check size={15} /> : <Copy size={15} />}
                        {copied ? 'Copied' : 'Copy link'}
                      </button>
                      {typeof navigator.share === 'function' && (
                        <button
                          type="button"
                          className="btn btn-outline flex-1"
                          onClick={() =>
                            navigator
                              .share({ title: 'Unda', text: 'Join me on Unda:', url: inviteUrl })
                              .catch(() => {})
                          }
                        >
                          <Share2 size={15} />
                          Share
                        </button>
                      )}
                    </div>
                  </>
                )}
              </div>
            ) : (
              <div className="col" style={{ gap: 12 }}>
                <div className="small muted">
                  Paste an invite link or enter the short code directly.
                </div>
                <input
                  className="input font-mono"
                  placeholder="Invite code or link"
                  value={codeInput}
                  onChange={(e) => setCodeInput(e.target.value)}
                />
                <button
                  type="button"
                  className="btn btn-primary btn-full"
                  disabled={redeemBusy || !codeInput.trim()}
                  onClick={async () => {
                    const cleaned = codeInput.trim().replace(/\/+$/, '').split('/').pop() ?? '';
                    setRedeemBusy(true);
                    await onRedeemInviteCode(cleaned);
                    setRedeemBusy(false);
                    setInviteOpen(false);
                  }}
                >
                  {redeemBusy && <Loader2 size={15} className="spin" />}
                  Accept invite
                </button>
              </div>
            )}
          </div>
        </div>
      )}
    </>
  );
};
