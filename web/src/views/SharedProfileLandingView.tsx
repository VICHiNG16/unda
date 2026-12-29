import React, { useEffect, useState } from 'react';
import { Loader2, Smartphone, UserPlus } from 'lucide-react';
import { BrandLogo } from '../components/Shared';
import { EmbeddedTrackCard } from '../components/SocialShared';
import { PreviewState } from '../lib/previewPlayer';
import { getProfileByUsername } from '../lib/socialApi';
import { SharedProfileCard, StreamingPlatformId, TrackSummary } from '../types';

interface SharedProfileLandingViewProps {
  username: string;
  preferredPlatform: StreamingPlatformId;
  previewState: PreviewState;
  onTogglePreview: (key: string, track: TrackSummary) => void;
  onSignInToAdd: (username: string) => void;
  onDismiss: () => void;
}

export const SharedProfileLandingView: React.FC<SharedProfileLandingViewProps> = ({
  username,
  preferredPlatform,
  previewState,
  onTogglePreview,
  onSignInToAdd,
  onDismiss,
}) => {
  const [card, setCard] = useState<SharedProfileCard | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    setLoading(true);
    setError(null);
    getProfileByUsername(username)
      .then((res) => {
        if (active) setCard(res);
      })
      .catch(() => {
        if (active) setError(`Could not find @${username}.`);
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [username]);

  const cleanUser = (card?.username || username).replace(/^@+/, '');

  return (
    <div className="content auth-content view-transition">
      <div className="card" style={{ padding: 24, gap: 16, textAlign: 'center', alignItems: 'center' }}>
        <BrandLogo size={42} />
        <span className="badge accent">UNDA PROFILE</span>

        {loading ? (
          <div className="row" style={{ gap: 8, padding: '16px 0' }}>
            <Loader2 size={16} className="spin" color="var(--primary)" />
            <span className="small muted">Loading @{username}...</span>
          </div>
        ) : error || !card ? (
          <div className="col" style={{ gap: 8 }}>
            <h2 className="display-title" style={{ fontSize: 20 }}>Profile unavailable</h2>
            <p className="small muted" style={{ margin: 0 }}>{error || 'This profile could not be loaded.'}</p>
          </div>
        ) : (
          <div className="col" style={{ gap: 14, width: '100%' }}>
            <div className="col" style={{ gap: 4, alignItems: 'center' }}>
              <div className="avatar lg">
                {(card.displayName || card.username).slice(0, 1).toUpperCase()}
              </div>
              <h2 className="display-title" style={{ fontSize: 22, marginTop: 6 }}>
                {card.displayName || card.username}
              </h2>
              <span className="mono-meta muted">@{card.username}</span>
              {card.bio && (
                <p className="small" style={{ margin: '6px 0 0', lineHeight: 1.5, color: 'var(--text-muted)' }}>
                  {card.bio}
                </p>
              )}
            </div>

            {card.anthemTrack && (
              <div className="col" style={{ gap: 6, textAlign: 'left', width: '100%' }}>
                <span className="mono-label tertiary">PINNED SONG</span>
                <EmbeddedTrackCard
                  track={card.anthemTrack}
                  previewKey={`shared-anthem-${card.id}`}
                  previewState={previewState}
                  preferredPlatform={preferredPlatform}
                  onTogglePreview={onTogglePreview}
                />
              </div>
            )}

            {card.favoriteTracks.length > 0 && (
              <div className="col" style={{ gap: 6, textAlign: 'left', width: '100%' }}>
                <span className="mono-label tertiary">FAVORITES</span>
                {card.favoriteTracks.slice(0, 4).map((track, idx) => (
                  <EmbeddedTrackCard
                    key={`shared-fav-${idx}-${track.title}`}
                    track={track}
                    previewKey={`shared-fav-${card.id}-${idx}`}
                    previewState={previewState}
                    preferredPlatform={preferredPlatform}
                    compact
                    onTogglePreview={onTogglePreview}
                  />
                ))}
              </div>
            )}
          </div>
        )}

        <div className="col" style={{ gap: 8, width: '100%' }}>
          <button
            type="button"
            className="btn btn-primary btn-full"
            onClick={() => onSignInToAdd(cleanUser)}
          >
            <UserPlus size={15} />
            Sign in to add @{cleanUser}
          </button>

          <a
            href={`unda://u/${encodeURIComponent(cleanUser)}`}
            className="btn btn-secondary btn-full"
          >
            <Smartphone size={15} />
            Open in Android app
          </a>
        </div>

        <button type="button" className="btn btn-ghost small" onClick={onDismiss}>
          Continue in web
        </button>
      </div>
    </div>
  );
};
