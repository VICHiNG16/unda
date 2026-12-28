import { FeedDisplayStatus, FeedItem } from '../types';

const PAUSE_STALE_MS = 10 * 60_000;
const PLAY_GRACE_MS = 60_000;

export function enrichFeedItem(
  item: Omit<FeedItem, 'displayStatus' | 'relativeTimeLabel'>,
  serverNowMs: number,
): FeedItem {
  let displayStatus: FeedDisplayStatus = 'RECENT';
  if (item.stateCode === 1) {
    if (!item.expectedEndAtEpochMs || item.expectedEndAtEpochMs + PLAY_GRACE_MS > serverNowMs) {
      displayStatus = 'LISTENING_NOW';
    }
  } else if (item.stateCode === 2) {
    if (serverNowMs - item.updatedAtEpochMs < PAUSE_STALE_MS) {
      displayStatus = 'PAUSED';
    }
  }

  let relativeTimeLabel = 'recent';
  if (displayStatus === 'LISTENING_NOW') {
    relativeTimeLabel = 'Live now';
  } else if (displayStatus === 'PAUSED') {
    relativeTimeLabel = 'Paused';
  } else {
    const diffMs = Math.max(0, serverNowMs - item.updatedAtEpochMs);
    const mins = Math.floor(diffMs / 60_000);
    const hours = Math.floor(diffMs / 3_600_000);
    const days = Math.floor(diffMs / 86_400_000);
    if (mins < 1) relativeTimeLabel = 'just now';
    else if (mins < 60) relativeTimeLabel = `${mins}m ago`;
    else if (hours < 24) relativeTimeLabel = `${hours}h ago`;
    else relativeTimeLabel = `${days}d ago`;
  }

  return {
    ...item,
    displayStatus,
    relativeTimeLabel,
  };
}
