import React, { useMemo, useState } from 'react';
import { Check, QrCode, RefreshCw, SquarePen, Users, X } from 'lucide-react';
import { LiveSignalBars } from '../components/Shared';
import { PreviewState } from '../lib/previewPlayer';
import {
  ChatRoom,
  FeedItem,
  FriendRequestItem,
  FriendSummary,
  StreamingPlatformId,
  TrackSummary,
} from '../types';
import { ChatView } from './ChatView';
import { FriendsView } from './FriendsView';

interface CircleViewProps {
  isSignedIn: boolean;
  currentUserId: string | null;
  rooms: ChatRoom[];
  roomsLoading: boolean;
  initialLoading?: boolean;
  activeRoomId: string | null;
  friends: FriendSummary[];
  requests: FriendRequestItem[];
  feedItems: FeedItem[];
  archiveTracks: TrackSummary[];
  favoriteTracks: TrackSummary[];
  nowPlayingTrack: TrackSummary | null;
  preferredPlatform: StreamingPlatformId;
  previewState: PreviewState;
  nowMs: number;
  onSelectRoom: (roomId: string | null) => void;
  onRefreshAll: () => Promise<void>;
  onSearchUsers: (query: string) => Promise<FriendSummary[]>;
  onSendRequest: (username: string) => Promise<void>;
  onRespondRequest: (userId: string, accept: boolean) => Promise<void>;
  onCreateInviteLink: () => Promise<string>;
  onRedeemInviteCode: (code: string) => Promise<void>;
  onMessageFriend: (userId: string) => void;
  onTogglePreview: (key: string, track: TrackSummary) => void;
  onOpenProfile: (userId: string) => void;
  onOpenAuth: () => void;
  onNotify: (text: string, isError?: boolean) => void;
}

export const CircleView: React.FC<CircleViewProps> = ({
  isSignedIn,
  currentUserId,
  rooms,
  roomsLoading,
  initialLoading = false,
  activeRoomId,
  friends,
  requests,
  feedItems,
  archiveTracks,
  favoriteTracks,
  nowPlayingTrack,
  preferredPlatform,
  previewState,
  nowMs,
  onSelectRoom,
  onRefreshAll,
  onSearchUsers,
  onSendRequest,
  onRespondRequest,
  onCreateInviteLink,
  onRedeemInviteCode,
  onMessageFriend,
  onTogglePreview,
  onOpenProfile,
  onOpenAuth,
  onNotify,
}) => {
  const [segment, setSegment] = useState<'chats' | 'people'>('chats');
  const [newGroupTick, setNewGroupTick] = useState(0);
  const [newMessageTick, setNewMessageTick] = useState(0);
  const [inviteTick, setInviteTick] = useState(0);

  const feedByUser = useMemo(
    () => new Map(feedItems.map((i) => [i.userId, i])),
    [feedItems],
  );

  const sortedFriends = useMemo(() => {
    return [...friends].sort((a, b) => {
      const aLive = feedByUser.get(a.userId)?.displayStatus === 'LISTENING_NOW' ? 1 : 0;
      const bLive = feedByUser.get(b.userId)?.displayStatus === 'LISTENING_NOW' ? 1 : 0;
      if (aLive !== bLive) return bLive - aLive;
      return (a.displayName || a.username).localeCompare(b.displayName || b.username);
    });
  }, [friends, feedByUser]);

  const liveCount = useMemo(
    () => friends.filter((f) => feedByUser.get(f.userId)?.displayStatus === 'LISTENING_NOW').length,
    [friends, feedByUser],
  );
  const unreadChatCount = useMemo(
    () => rooms.reduce((sum, r) => sum + r.unreadCount, 0),
    [rooms],
  );
  const incomingRequests = useMemo(
    () => requests.filter((r) => r.incoming),
    [requests],
  );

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
            <span className="mono-label tertiary">CIRCLE &amp; CHAT</span>
            <div className="col" style={{ gap: 6 }}>
              <h2 className="modal-title" style={{ fontSize: 19 }}>
                Listen &amp; chat with friends
              </h2>
              <p className="small muted" style={{ margin: 0, lineHeight: 1.55 }}>
                Sign in to see what friends are playing live, send playable tracks in DMs or groups, and add friends by username or invite link.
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

  // Full-screen conversation thread when a DM or group is open
  if (activeRoomId) {
    return (
      <ChatView
        isSignedIn={isSignedIn}
        currentUserId={currentUserId}
        rooms={rooms}
        roomsLoading={roomsLoading}
        activeRoomId={activeRoomId}
        friends={friends}
        archiveTracks={archiveTracks}
        favoriteTracks={favoriteTracks}
        nowPlayingTrack={nowPlayingTrack}
        preferredPlatform={preferredPlatform}
        previewState={previewState}
        nowMs={nowMs}
        onSelectRoom={onSelectRoom}
        onRefreshRooms={onRefreshAll}
        onTogglePreview={onTogglePreview}
        onOpenProfile={onOpenProfile}
        onOpenAuth={onOpenAuth}
        onNotify={onNotify}
      />
    );
  }

  const subtitleParts: string[] = [];
  if (liveCount > 0) subtitleParts.push(`${liveCount} live`);
  if (unreadChatCount > 0) subtitleParts.push(`${unreadChatCount} unread`);
  if (subtitleParts.length === 0) subtitleParts.push(`${friends.length} in circle`);

  return (
    <>
      <header className="top-bar">
        <div>
          <h1>Friends</h1>
          <div className={`top-bar-sub ${liveCount > 0 || unreadChatCount > 0 ? '' : 'muted'}`}>
            {liveCount > 0 && <span className="status-dot" />}
            {subtitleParts.join(' · ')}
          </div>
        </div>
        <div className="top-actions">
          <button
            type="button"
            className="icon-btn bordered"
            title="New message"
            aria-label="New message"
            onClick={() => {
              setSegment('chats');
              setNewMessageTick((n) => n + 1);
            }}
          >
            <SquarePen size={15} />
          </button>
          <button
            type="button"
            className="icon-btn bordered"
            title="New group"
            aria-label="New group"
            onClick={() => {
              setSegment('chats');
              setNewGroupTick((n) => n + 1);
            }}
          >
            <Users size={15} />
          </button>
          <button
            type="button"
            className="icon-btn bordered"
            title="Invite friends"
            aria-label="Invite friends"
            onClick={() => {
              setSegment('people');
              setInviteTick((n) => n + 1);
            }}
          >
            <QrCode size={15} />
          </button>
          <button
            type="button"
            className="icon-btn bordered"
            title="Refresh"
            aria-label="Refresh"
            onClick={() => onRefreshAll()}
          >
            <RefreshCw size={15} className={roomsLoading ? 'spin' : ''} />
          </button>
        </div>
      </header>

      <main className="content">
        {/* Horizontal Listening Now Strip (live friends first, 1-tap opens DM) */}
        {sortedFriends.length > 0 && (
          <div className="live-friends-rail" aria-label="Friends listening status">
            {sortedFriends.map((f) => {
              const feed = feedByUser.get(f.userId);
              const isLive = feed?.displayStatus === 'LISTENING_NOW';
              const label = f.displayName || f.username;
              return (
                <button
                  key={f.userId}
                  type="button"
                  className={`live-friend-chip ${isLive ? 'is-live' : ''}`}
                  title={
                    isLive && feed?.track?.title
                      ? `Message ${label} · Listening to ${feed.track.title}`
                      : `Message ${label}`
                  }
                  onClick={() => onMessageFriend(f.userId)}
                >
                  <div className="live-friend-avatar">
                    {label.slice(0, 1).toUpperCase()}
                    {isLive && <span className="live-friend-dot" />}
                  </div>
                  <div className="col" style={{ gap: 1, minWidth: 0 }}>
                    <div className="row" style={{ gap: 5, minWidth: 0 }}>
                      <span className="small bold truncate" style={{ fontSize: 12.5 }}>{label}</span>
                      {isLive && <LiveSignalBars animating color="var(--primary)" height={8} />}
                    </div>
                    <span
                      className="tiny truncate"
                      style={{ color: isLive ? 'var(--primary)' : 'var(--text-tertiary)' }}
                    >
                      {isLive && feed?.track?.title ? feed.track.title : `@${f.username}`}
                    </span>
                  </div>
                </button>
              );
            })}
          </div>
        )}

        {/* Inline Incoming Friend Request Banner (shown on Chats tab only; People tab lists all requests) */}
        {segment === 'chats' && incomingRequests.length > 0 && (
          <div className="inline-req-card">
            <div className="col" style={{ gap: 1, minWidth: 0 }}>
              <span className="mono-label" style={{ color: 'var(--primary)', fontSize: 9.5 }}>
                {incomingRequests.length === 1
                  ? 'FRIEND REQUEST'
                  : `${incomingRequests.length} FRIEND REQUESTS`}
              </span>
              <span className="small bold truncate">
                {incomingRequests[0].displayName || incomingRequests[0].username}{' '}
                <span className="muted" style={{ fontWeight: 400 }}>
                  @{incomingRequests[0].username}
                </span>
              </span>
            </div>
            <div className="row" style={{ gap: 6, flexShrink: 0 }}>
              <button
                type="button"
                className="icon-btn sm surface"
                aria-label="Decline request"
                onClick={() => onRespondRequest(incomingRequests[0].userId, false)}
              >
                <X size={14} />
              </button>
              <button
                type="button"
                className="btn btn-primary btn-sm"
                onClick={() => onRespondRequest(incomingRequests[0].userId, true)}
              >
                <Check size={13} />
                Accept
              </button>
            </div>
          </div>
        )}

        {/* Clean Chats | People Segmented Switch */}
        <div className="segmented" role="tablist" aria-label="Friends section">
          <button
            type="button"
            role="tab"
            aria-selected={segment === 'chats'}
            className={segment === 'chats' ? 'active' : ''}
            onClick={() => setSegment('chats')}
          >
            Chats{unreadChatCount > 0 ? ` (${unreadChatCount > 99 ? '99+' : unreadChatCount})` : ''}
          </button>
          <button
            type="button"
            role="tab"
            aria-selected={segment === 'people'}
            className={segment === 'people' ? 'active' : ''}
            onClick={() => setSegment('people')}
          >
            People{incomingRequests.length > 0 ? ` (${incomingRequests.length})` : ''}
          </button>
        </div>

        <div key={segment} className="view-transition">
        {segment === 'chats' ? (
          <ChatView
            embedded
            externalNewGroupTick={newGroupTick}
            externalNewMessageTick={newMessageTick}
            isSignedIn={isSignedIn}
            currentUserId={currentUserId}
            rooms={rooms}
            roomsLoading={roomsLoading}
            activeRoomId={null}
            friends={friends}
            archiveTracks={archiveTracks}
            favoriteTracks={favoriteTracks}
            nowPlayingTrack={nowPlayingTrack}
            preferredPlatform={preferredPlatform}
            previewState={previewState}
            nowMs={nowMs}
            onSelectRoom={onSelectRoom}
            onRefreshRooms={onRefreshAll}
            onTogglePreview={onTogglePreview}
            onOpenProfile={onOpenProfile}
            onOpenAuth={onOpenAuth}
            onNotify={onNotify}
          />
        ) : (
          <FriendsView
            embedded
            initialLoading={initialLoading}
            externalInviteTick={inviteTick}
            isSignedIn={isSignedIn}
            friends={friends}
            requests={requests}
            feedItems={feedItems}
            onSearchUsers={onSearchUsers}
            onSendRequest={onSendRequest}
            onRespondRequest={onRespondRequest}
            onCreateInviteLink={onCreateInviteLink}
            onRedeemInviteCode={onRedeemInviteCode}
            onOpenProfile={onOpenProfile}
            onMessageFriend={onMessageFriend}
            onOpenAuth={onOpenAuth}
            onNotify={onNotify}
          />
        )}
        </div>
      </main>
    </>
  );
};
