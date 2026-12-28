import { TrackSummary } from '../types';

export interface PreviewState {
  activeTrackKey: string | null;
  trackTitle: string | null;
  trackArtist: string | null;
  coverUrl: string | null;
  isLoading: boolean;
  isPlaying: boolean;
  isPaused: boolean;
  progress: number;
  providerLabel: string | null;
  errorMessage: string | null;
}

const EMPTY_STATE: PreviewState = {
  activeTrackKey: null,
  trackTitle: null,
  trackArtist: null,
  coverUrl: null,
  isLoading: false,
  isPlaying: false,
  isPaused: false,
  progress: 0,
  providerLabel: null,
  errorMessage: null,
};

function fetchDeezerJsonp(deezerId: number, timeoutMs = 4000): Promise<string | null> {
  return new Promise((resolve) => {
    const cbName = `__utDz_${deezerId}_${Date.now()}_${Math.floor(Math.random() * 10000)}`;
    const script = document.createElement('script');
    let settled = false;

    const cleanup = () => {
      try {
        delete (window as unknown as Record<string, unknown>)[cbName];
      } catch {
        (window as unknown as Record<string, unknown>)[cbName] = undefined;
      }
      script.remove();
    };

    const timer = window.setTimeout(() => {
      if (!settled) {
        settled = true;
        cleanup();
        resolve(null);
      }
    }, timeoutMs);

    (window as unknown as Record<string, unknown>)[cbName] = (data: { preview?: string; error?: unknown }) => {
      if (settled) return;
      settled = true;
      window.clearTimeout(timer);
      cleanup();
      if (data && !data.error && typeof data.preview === 'string' && data.preview.length > 0) {
        resolve(data.preview);
      } else {
        resolve(null);
      }
    };

    script.src = `https://api.deezer.com/track/${deezerId}?output=jsonp&callback=${cbName}`;
    script.onerror = () => {
      if (settled) return;
      settled = true;
      window.clearTimeout(timer);
      cleanup();
      resolve(null);
    };
    document.head.appendChild(script);
  });
}

async function resolvePreviewUrl(track: TrackSummary): Promise<{ url: string; providerLabel: string } | null> {
  if (track.deezerId) {
    const dz = await fetchDeezerJsonp(track.deezerId);
    if (dz) return { url: dz, providerLabel: 'Deezer' };
  }
  if (track.itunesId) {
    try {
      const res = await fetch(`https://itunes.apple.com/lookup?id=${track.itunesId}`);
      if (res.ok) {
        const json = await res.json();
        const url = json?.results?.[0]?.previewUrl;
        if (typeof url === 'string' && url) return { url, providerLabel: 'Apple Music' };
      }
    } catch {
      // fall through to search
    }
  }
  const term = `${track.artist} ${track.title}`.trim();
  if (term) {
    try {
      const res = await fetch(`https://itunes.apple.com/search?entity=song&limit=1&term=${encodeURIComponent(term)}`);
      if (res.ok) {
        const json = await res.json();
        const url = json?.results?.[0]?.previewUrl;
        if (typeof url === 'string' && url) return { url, providerLabel: 'Apple Music' };
      }
    } catch {
      // ignore
    }
  }
  return null;
}

class WebPreviewController {
  private audio: HTMLAudioElement | null = null;
  private listeners = new Set<(s: PreviewState) => void>();
  private state: PreviewState = { ...EMPTY_STATE };
  private reqToken = 0;

  subscribe(fn: (s: PreviewState) => void): () => void {
    this.listeners.add(fn);
    fn(this.state);
    return () => this.listeners.delete(fn);
  }

  private setState(patch: PreviewState) {
    this.state = patch;
    this.listeners.forEach((fn) => fn(this.state));
  }

  private ensureAudio(): HTMLAudioElement {
    if (this.audio) return this.audio;
    const a = new Audio();
    a.preload = 'auto';
    a.addEventListener('timeupdate', () => {
      const dur = a.duration && Number.isFinite(a.duration) ? a.duration : 30;
      const frac = Math.min(1, Math.max(0, a.currentTime / dur));
      this.setState({ ...this.state, progress: frac });
    });
    a.addEventListener('playing', () => {
      this.setState({ ...this.state, isPlaying: true, isPaused: false, isLoading: false, errorMessage: null });
    });
    a.addEventListener('pause', () => {
      if (!a.ended && this.state.activeTrackKey) {
        this.setState({ ...this.state, isPlaying: false, isPaused: true, isLoading: false });
      }
    });
    a.addEventListener('ended', () => {
      this.stop();
    });
    a.addEventListener('error', () => {
      if (this.state.activeTrackKey) {
        this.setState({
          ...this.state,
          isLoading: false,
          isPlaying: false,
          isPaused: false,
          errorMessage: 'Preview playback failed.',
        });
      }
    });
    this.audio = a;
    return a;
  }

  async toggle(trackKey: string, track: TrackSummary) {
    if (this.state.activeTrackKey === trackKey && (this.state.isPlaying || this.state.isLoading)) {
      this.stop();
      return;
    }
    if (this.state.activeTrackKey === trackKey && this.state.isPaused && this.audio) {
      this.audio.play().catch(() => {
        this.setState({ ...this.state, isPaused: false, errorMessage: 'Browser blocked autoplay.' });
      });
      return;
    }

    const token = ++this.reqToken;
    this.audio?.pause();
    this.setState({
      activeTrackKey: trackKey,
      trackTitle: track.title,
      trackArtist: track.artist,
      coverUrl: track.coverUrl ?? null,
      isLoading: true,
      isPlaying: false,
      isPaused: false,
      progress: 0,
      providerLabel: null,
      errorMessage: null,
    });

    const resolved = await resolvePreviewUrl(track);
    if (token !== this.reqToken) return;
    if (!resolved) {
      this.setState({
        ...this.state,
        isLoading: false,
        errorMessage: 'Preview unavailable for this track.',
      });
      return;
    }

    const a = this.ensureAudio();
    this.setState({ ...this.state, providerLabel: resolved.providerLabel });
    a.src = resolved.url;
    a.currentTime = 0;
    try {
      await a.play();
    } catch {
      if (token !== this.reqToken) return;
      // Ready state still loaded so user can tap Play again on strict autoplay policies
      this.setState({
        ...this.state,
        isLoading: false,
        isPlaying: false,
        isPaused: true,
        errorMessage: 'Tap Play in the bottom bar to start audio.',
      });
    }
  }

  pauseOrResume() {
    if (!this.audio || !this.state.activeTrackKey) return;
    if (this.state.isPlaying) {
      this.audio.pause();
    } else {
      this.audio.play().catch(() => {
        this.setState({ ...this.state, errorMessage: 'Tap again to start audio playback.' });
      });
    }
  }

  stop() {
    this.reqToken++;
    if (this.audio) {
      this.audio.pause();
      this.audio.removeAttribute('src');
      this.audio.load();
    }
    this.setState({ ...EMPTY_STATE });
  }
}

export const previewPlayer = new WebPreviewController();
