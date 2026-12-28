import React, { useEffect, useState } from 'react';
import QRCode from 'qrcode';
import {
  Activity,
  ExternalLink,
  Flag,
  Loader2,
  Music,
  Pause,
  Play,
  Square,
} from 'lucide-react';
import {
  buildOpenUrl,
  FeedItem,
  isTrackResolved,
  PLATFORMS,
  StreamingPlatformId,
  VibeEmoji,
} from '../types';
import { PreviewState } from '../lib/previewPlayer';

/** Underlying RPC reaction key kept strictly non-visual for zero-backend compatibility. */
export const RESONATE_WIRE_KEY: VibeEmoji = '\u{1F525}';

export function formatMmSs(ms: number): string {
  const totalSec = Math.max(0, Math.floor(ms / 1000));
  const m = Math.floor(totalSec / 60);
  const s = totalSec % 60;
  return `${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`;
}

/** Stitch Onda BrandLogo: obsidian disc, alabaster open cue ring, sage dot + asymmetric waveform bars. */
export const BrandLogo: React.FC<{ size?: number }> = ({ size = 32 }) => (
  <svg
    width={size}
    height={size}
    viewBox="0 0 60 60"
    fill="none"
    xmlns="http://www.w3.org/2000/svg"
    aria-hidden="true"
    style={{ flexShrink: 0, display: 'block' }}
  >
    <rect x="0.5" y="0.5" width="59" height="59" rx="16" fill="#181A1E" stroke="#25282E" />
    <path
      d="M 48.8 23.2 A 20 20 0 1 1 36.8 11.2"
      stroke="#EDEFF2"
      strokeWidth="2.6"
      strokeLinecap="round"
    />
    <circle cx="44.2" cy="15.8" r="3.1" fill="#9CC7B0" />
    <rect x="21" y="26" width="4" height="12" rx="2" fill="#EDEFF2" />
    <rect x="28" y="19" width="4" height="22" rx="2" fill="#9CC7B0" />
    <rect x="35" y="24" width="4" height="14" rx="2" fill="#EDEFF2" />
  </svg>
);

export const LiveSignalBars: React.FC<{
  animating?: boolean;
  color?: string;
  height?: number;
}> = ({ animating = true, color = 'var(--primary)', height = 10 }) => (
  <span
    className={`signal-bars ${animating ? 'animating' : ''}`}
    style={{ color, height }}
    aria-hidden="true"
  >
    <span className="signal-bar" />
    <span className="signal-bar" />
    <span className="signal-bar" />
  </span>
);

export const CoverArt: React.FC<{
  url?: string | null;
  alt: string;
  size?: 'sm' | 'md' | 'lg' | 'focus';
}> = ({ url, alt, size = 'lg' }) => {
  const [failed, setFailed] = useState(false);
  useEffect(() => setFailed(false), [url]);
  const cls = size === 'focus'
    ? 'cover-focus'
    : size === 'sm'
    ? 'cover sm'
    : size === 'md'
    ? 'cover md'
    : 'cover';

  if (url && !failed) {
    return <img src={url} alt={alt} className={cls} onError={() => setFailed(true)} />;
  }
  return (
    <div className={cls} aria-label={alt}>
      <Music size={size === 'focus' ? 42 : size === 'sm' ? 16 : 22} color="#5C616B" />
    </div>
  );
};

export const PlayRingButton: React.FC<{
  isPlaying: boolean;
  isLoading: boolean;
  progress: number;
  size?: 'sm' | 'md';
  onClick: (e: React.MouseEvent) => void;
  ariaLabel?: string;
}> = ({ isPlaying, isLoading, progress, size = 'md', onClick, ariaLabel }) => {
  const dim = size === 'sm' ? 36 : 40;
  const r = size === 'sm' ? 16.5 : 18.5;
  const c = 2 * Math.PI * r;
  const offset = c * (1 - Math.max(0, Math.min(1, progress)));

  return (
    <div className={`play-ring ${size === 'sm' ? 'sm' : ''} ${isPlaying ? 'playing' : ''}`}>
      {isPlaying && (
        <svg className="ring-svg" viewBox={`0 0 ${dim} ${dim}`}>
          <circle cx={dim / 2} cy={dim / 2} r={r} fill="none" stroke="#343842" strokeWidth="2" />
          <circle
            cx={dim / 2}
            cy={dim / 2}
            r={r}
            fill="none"
            stroke="#9CC7B0"
            strokeWidth="2"
            strokeDasharray={c}
            strokeDashoffset={offset}
            strokeLinecap="round"
          />
        </svg>
      )}
      <button
        type="button"
        className={`icon-btn ${isPlaying ? 'active' : ''}`}
        onClick={onClick}
        aria-label={ariaLabel ?? (isPlaying ? 'Pause preview' : 'Play preview')}
      >
        {isLoading ? (
          <Loader2 size={size === 'sm' ? 14 : 15} className="spin" />
        ) : isPlaying ? (
          <Pause size={size === 'sm' ? 14 : 15} />
        ) : (
          <Play size={size === 'sm' ? 14 : 15} style={{ marginLeft: 1.5 }} />
        )}
      </button>
    </div>
  );
};

export const FloatingMiniPlayer: React.FC<{
  state: PreviewState;
  onPauseOrResume: () => void;
  onStop: () => void;
}> = ({ state, onPauseOrResume, onStop }) => {
  if (!state.activeTrackKey || (!state.isPlaying && !state.isLoading && !state.isPaused)) {
    return null;
  }

  return (
    <div className="mini-player" role="region" aria-label="30s preview player">
      <div className="mini-player-inner">
        <CoverArt url={state.coverUrl} alt={state.trackTitle ?? 'Preview'} size="sm" />
        <div className="col flex-1" style={{ gap: 2 }}>
          <div className="small bold truncate">{state.trackTitle ?? '30s Preview'}</div>
          <div className="mono-meta muted truncate" style={{ fontSize: 10.5 }}>
            {state.trackArtist ?? ''}
            {state.isLoading ? ' · loading' : state.providerLabel ? ` · ${state.providerLabel.toLowerCase()}` : ''}
          </div>
        </div>
        <button
          type="button"
          className={`icon-btn sm ${state.isPlaying ? 'active' : 'surface'}`}
          onClick={onPauseOrResume}
          disabled={state.isLoading}
          aria-label={state.isPlaying ? 'Pause preview' : 'Resume preview'}
        >
          {state.isLoading ? (
            <Loader2 size={14} className="spin" />
          ) : state.isPlaying ? (
            <Pause size={14} />
          ) : (
            <Play size={14} style={{ marginLeft: 1.5 }} />
          )}
        </button>
        <button type="button" className="icon-btn sm" onClick={onStop} aria-label="Stop preview">
          <Square size={13} />
        </button>
      </div>
      <div className="progress-track" style={{ borderRadius: 0, height: 3 }}>
        <div className="progress-fill" style={{ width: `${state.isLoading ? 0 : state.progress * 100}%` }} />
      </div>
    </div>
  );
};

export const TrackFeedCard: React.FC<{
  item: FeedItem;
  previewKey: string;
  previewState: PreviewState;
  preferredPlatform: StreamingPlatformId;
  nowMs: number;
  isDemo: boolean;
  isOwnCard?: boolean;
  onTogglePreview: () => void;
  onUserClick?: () => void;
  onToggleVibe?: (emoji: VibeEmoji) => void;
  onReportWrongMatch?: () => void;
}> = ({
  item,
  previewKey,
  previewState,
  preferredPlatform,
  nowMs,
  isDemo,
  isOwnCard = false,
  onTogglePreview,
  onUserClick,
  onToggleVibe,
  onReportWrongMatch,
}) => {
  const isLive = item.displayStatus === 'LISTENING_NOW';
  const isPaused = item.displayStatus === 'PAUSED';
  const isCurrent = previewState.activeTrackKey === previewKey;
  const plat = PLATFORMS[item.sourceApp] ?? PLATFORMS.other;
  const prefPlat = PLATFORMS[preferredPlatform] ?? PLATFORMS.spotify;

  let songProgress: number | null = null;
  let elapsedMs = 0;
  if (isLive && item.track.durationMs && item.track.durationMs > 0 && item.expectedEndAtEpochMs) {
    const remaining = Math.max(0, item.expectedEndAtEpochMs - nowMs);
    elapsedMs = Math.max(0, item.track.durationMs - remaining);
    songProgress = Math.max(0, Math.min(1, elapsedMs / item.track.durationMs));
  }

  const totalReactions = item.reactions.reduce((sum, r) => sum + r.count, 0);
  const reactedByMe = item.reactions.some((r) => r.reactedByMe);
  const senderNames = Array.from(new Set(item.reactions.flatMap((r) => r.senders)));
  const canReport = Boolean(onReportWrongMatch && !isDemo && isTrackResolved(item.track));

  return (
    <article
      className={`card ${onUserClick ? 'card-clickable' : ''}`}
      onClick={onUserClick}
    >
      <div className="row-between">
        <div className="row flex-1" style={{ gap: 8 }}>
          <div className={`avatar sm ${isLive ? 'live' : isPaused ? 'paused' : ''}`}>
            {(item.displayName || item.username).slice(0, 1).toUpperCase()}
          </div>
          <span className="small semibold truncate">{item.displayName || item.username}</span>
          {isLive && (
            <span className="badge accent">
              <LiveSignalBars animating color="var(--primary)" height={8} />
              LIVE
            </span>
          )}
          {isPaused && <span className="badge warn">PAUSED</span>}
        </div>
        <span className="mono-meta tertiary" style={{ fontSize: 10.5, flexShrink: 0 }}>
          {plat.shortLabel.toUpperCase()}
          {isLive && songProgress !== null
            ? ` · ${formatMmSs(elapsedMs)}`
            : !isLive
            ? ` · ${item.relativeTimeLabel}`
            : ''}
        </span>
      </div>

      <div className="row" style={{ gap: 12 }}>
        <CoverArt url={item.track.coverUrl} alt={item.track.title} />
        <div className="col flex-1" style={{ gap: 2 }}>
          <div className="bold truncate" style={{ fontSize: 16, letterSpacing: '-0.01em' }}>
            {item.track.title}
          </div>
          <div className="small muted truncate">{item.track.artist}</div>
          {isCurrent && (previewState.isPlaying || previewState.isLoading) && previewState.providerLabel && (
            <div className="mono-label" style={{ color: 'var(--primary)', fontSize: 10, marginTop: 2 }}>
              PREVIEW · {previewState.providerLabel}
            </div>
          )}
        </div>

        <div className="row" style={{ gap: 6 }}>
          <PlayRingButton
            isPlaying={isCurrent && previewState.isPlaying}
            isLoading={isCurrent && previewState.isLoading}
            progress={isCurrent ? previewState.progress : 0}
            onClick={(e) => {
              e.stopPropagation();
              onTogglePreview();
            }}
          />

          <a
            href={buildOpenUrl(preferredPlatform, item.track)}
            target="_blank"
            rel="noreferrer"
            className="icon-btn surface"
            title={`Open in ${prefPlat.displayName}`}
            aria-label={`Open in ${prefPlat.displayName}`}
            onClick={(e) => e.stopPropagation()}
          >
            <ExternalLink size={15} />
          </a>
        </div>
      </div>

      {songProgress !== null && (
        <div className="progress-track">
          <div className="progress-fill" style={{ width: `${songProgress * 100}%` }} />
        </div>
      )}

      {(onToggleVibe || (isOwnCard && totalReactions > 0) || canReport) && (
        <div className="card-footer" onClick={(e) => e.stopPropagation()}>
          <div>
            {onToggleVibe ? (
              <button
                type="button"
                className={`resonate-btn ${reactedByMe ? 'active' : ''}`}
                onClick={() => onToggleVibe(RESONATE_WIRE_KEY)}
                aria-pressed={reactedByMe}
                aria-label={reactedByMe ? 'Remove resonance' : 'Resonate with this track'}
                title={senderNames.length ? `From: ${senderNames.join(', ')}` : 'Send a resonance'}
              >
                <Activity size={12} strokeWidth={2} />
                <span>{reactedByMe ? 'Resonated' : 'Resonate'}</span>
                {totalReactions > 0 && <span className="resonate-count">{totalReactions}</span>}
              </button>
            ) : totalReactions > 0 ? (
              <span
                className="resonate-readonly"
                title={senderNames.length ? `From: ${senderNames.join(', ')}` : undefined}
              >
                <Activity size={11} strokeWidth={2} />
                <span>
                  {totalReactions} {totalReactions === 1 ? 'resonance' : 'resonances'}
                </span>
              </span>
            ) : null}
          </div>

          {canReport && (
            <button
              type="button"
              className="report-link"
              onClick={onReportWrongMatch}
            >
              <Flag size={11} />
              <span>Report</span>
            </button>
          )}
        </div>
      )}
    </article>
  );
};

export const QrCodeBox: React.FC<{ content: string; size?: number; label?: string }> = ({
  content,
  size = 188,
  label,
}) => {
  const [dataUrl, setDataUrl] = useState<string>('');
  useEffect(() => {
    let active = true;
    QRCode.toDataURL(content, {
      width: size * 2,
      margin: 1,
      color: {
        dark: '#101113',
        light: '#EDEFF2',
      },
    })
      .then((url) => {
        if (active) setDataUrl(url);
      })
      .catch(() => {});
    return () => {
      active = false;
    };
  }, [content, size]);

  return (
    <div className="qr-plate-wrap">
      <div className="qr-frame">
        {dataUrl ? (
          <img
            src={dataUrl}
            alt="Invite QR code"
            width={size}
            height={size}
            style={{ display: 'block', borderRadius: 6 }}
          />
        ) : (
          <div style={{ width: size, height: size, display: 'grid', placeItems: 'center', color: '#101113' }}>
            <Loader2 size={24} className="spin" />
          </div>
        )}
      </div>
      {label && <span className="mono-label tertiary">{label}</span>}
    </div>
  );
};
