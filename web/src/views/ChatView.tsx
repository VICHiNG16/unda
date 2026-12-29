import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  ArrowLeft,
  Check,
  Info,
  Loader2,
  LogOut,
  MessageCircle,
  Music,
  Plus,
  RefreshCw,
  Search,
  Send,
  SquarePen,
  UserPlus,
  Users,
  X,
} from 'lucide-react';
import { LiveSignalBars } from '../components/Shared';
import { EmbeddedTrackCard, TrackPickerModal } from '../components/SocialShared';
import { PreviewState } from '../lib/previewPlayer';
import {
  addChatGroupMembers,
  createChatGroup,
  formatDateDivider,
  formatShortRelativeTime,
  getChatMessages,
  leaveChatGroup,
  mapChatMessage,
  openOrCreateDm,
  sendChatMessage,
  updateChatGroup,
} from '../lib/socialApi';
import { supabase } from '../lib/supabase';
import {
  ChatMessage,
  ChatRoom,
  FriendSummary,
  StreamingPlatformId,
  TrackSummary,
} from '../types';

interface ChatViewProps {
  isSignedIn: boolean;
  currentUserId: string | null;
  rooms: ChatRoom[];
  roomsLoading: boolean;
  activeRoomId: string | null;
  friends: FriendSummary[];
  archiveTracks: TrackSummary[];
  favoriteTracks: TrackSummary[];
  nowPlayingTrack: TrackSummary | null;
  preferredPlatform: StreamingPlatformId;
  previewState: PreviewState;
  nowMs: number;
  onSelectRoom: (roomId: string | null) => void;
  onRefreshRooms: () => Promise<void>;
  onTogglePreview: (key: string, track: TrackSummary) => void;
  onOpenProfile: (userId: string) => void;
  onOpenAuth: () => void;
  onNotify: (text: string, isError?: boolean) => void;
  embedded?: boolean;
  externalNewGroupTick?: number;
  externalNewMessageTick?: number;
}

function mergeMessages(existing: ChatMessage[], incoming: ChatMessage[]): ChatMessage[] {
  if (incoming.length === 0) return existing;
  const map = new Map<number, ChatMessage>();
  for (const m of existing) map.set(m.id, m);
  for (const m of incoming) map.set(m.id, m);
  return Array.from(map.values()).sort((a, b) => a.id - b.id);
}

export const ChatView: React.FC<ChatViewProps> = ({
  isSignedIn,
  currentUserId,
  rooms,
  roomsLoading,
  activeRoomId,
  friends,
  archiveTracks,
  favoriteTracks,
  nowPlayingTrack,
  preferredPlatform,
  previewState,
  nowMs,
  onSelectRoom,
  onRefreshRooms,
  onTogglePreview,
  onOpenProfile,
  onOpenAuth,
  onNotify,
  embedded = false,
  externalNewGroupTick = 0,
  externalNewMessageTick = 0,
}) => {
  // Inbox state
  const [search, setSearch] = useState('');
  const [kindFilter, setKindFilter] = useState<'all' | 'group' | 'dm'>('all');
  const [showNewGroup, setShowNewGroup] = useState(false);
  const [showNewDm, setShowNewDm] = useState(false);

  // New group form
  const [groupName, setGroupName] = useState('');
  const [groupSub, setGroupSub] = useState('');
  const [selectedMemberIds, setSelectedMemberIds] = useState<string[]>([]);
  const [creatingGroup, setCreatingGroup] = useState(false);

  // New DM search
  const [dmQuery, setDmQuery] = useState('');
  const [openingDmId, setOpeningDmId] = useState<string | null>(null);

  useEffect(() => {
    if (externalNewGroupTick > 0) {
      setGroupName('');
      setGroupSub('');
      setSelectedMemberIds([]);
      setShowNewGroup(true);
    }
  }, [externalNewGroupTick]);

  useEffect(() => {
    if (externalNewMessageTick > 0) {
      setDmQuery('');
      setShowNewDm(true);
    }
  }, [externalNewMessageTick]);

  // Active room messages state
  const [messages, setMessages] = useState<ChatMessage[]>([]);
  const [msgsLoading, setMsgsLoading] = useState(false);
  const [loadingEarlier, setLoadingEarlier] = useState(false);
  const [hasEarlier, setHasEarlier] = useState(false);
  const [draftBody, setDraftBody] = useState('');
  const [draftTrack, setDraftTrack] = useState<TrackSummary | null>(null);
  const [sending, setSending] = useState(false);
  const [showTrackPicker, setShowTrackPicker] = useState(false);

  // Group info modal
  const [showGroupInfo, setShowGroupInfo] = useState(false);
  const [editName, setEditName] = useState('');
  const [editSub, setEditSub] = useState('');
  const [savingGroup, setSavingGroup] = useState(false);
  const [addMemberIds, setAddMemberIds] = useState<string[]>([]);
  const [addingMembers, setAddingMembers] = useState(false);
  const [confirmLeave, setConfirmLeave] = useState(false);
  const [leaving, setLeaving] = useState(false);

  const listEndRef = useRef<HTMLDivElement | null>(null);
  const lastMsgIdRef = useRef<number>(0);

  const activeRoom = useMemo(
    () => (activeRoomId ? rooms.find((r) => r.roomId === activeRoomId) ?? null : null),
    [rooms, activeRoomId],
  );

  useEffect(() => {
    lastMsgIdRef.current = messages.length > 0 ? messages[messages.length - 1].id : 0;
  }, [messages]);

  const scrollToBottom = useCallback((smooth = false) => {
    window.requestAnimationFrame(() => {
      listEndRef.current?.scrollIntoView({ behavior: smooth ? 'smooth' : 'auto', block: 'end' });
    });
  }, []);

  // Load initial messages for active room + Realtime subscription + 5s delta fallback
  useEffect(() => {
    if (!isSignedIn || !activeRoomId) {
      setMessages([]);
      setHasEarlier(false);
      return;
    }

    let cancelled = false;
    setMsgsLoading(true);
    setMessages([]);
    setHasEarlier(false);
    setDraftTrack(null);

    getChatMessages({ roomId: activeRoomId, limit: 40 })
      .then((rows) => {
        if (cancelled) return;
        setMessages(rows);
        setHasEarlier(rows.length >= 40);
        scrollToBottom(false);
        onRefreshRooms();
      })
      .catch((err) => {
        if (!cancelled) onNotify(String((err as Error)?.message ?? err), true);
      })
      .finally(() => {
        if (!cancelled) setMsgsLoading(false);
      });

    // Supabase Realtime subscription filtered by room_id
    const channel = supabase
      ? supabase
          .channel(`chat_room_${activeRoomId}`)
          .on(
            'postgres_changes',
            {
              event: 'INSERT',
              schema: 'public',
              table: 'chat_messages',
              filter: `room_id=eq.${activeRoomId}`,
            },
            (payload) => {
              const row = payload.new as Record<string, unknown> | undefined;
              if (!row) return;
              const incomingId = Number(row.id ?? 0);
              if (!incomingId || incomingId <= lastMsgIdRef.current) return;
              // Fetch enriched delta with sender username/display_name and resolved track
              getChatMessages({
                roomId: activeRoomId,
                afterId: lastMsgIdRef.current > 0 ? lastMsgIdRef.current : undefined,
                limit: 20,
              })
                .then((delta) => {
                  if (cancelled || delta.length === 0) return;
                  setMessages((prev) => mergeMessages(prev, delta));
                  scrollToBottom(true);
                  onRefreshRooms();
                })
                .catch(() => {
                  if (cancelled) return;
                  const mapped = mapChatMessage(row);
                  setMessages((prev) =>
                    prev.some((m) => m.id === incomingId)
                      ? prev
                      : mergeMessages(prev, [mapped]),
                  );
                });
            },
          )
          .subscribe()
      : null;

    // Lightweight 5s delta fallback polling
    const poll = window.setInterval(() => {
      if (cancelled || document.hidden) return;
      const afterId = lastMsgIdRef.current;
      getChatMessages({
        roomId: activeRoomId,
        afterId: afterId > 0 ? afterId : undefined,
        limit: 30,
      })
        .then((delta) => {
          if (cancelled || delta.length === 0) return;
          setMessages((prev) => {
            const next = mergeMessages(prev, delta);
            if (next.length > prev.length) {
              scrollToBottom(true);
              onRefreshRooms();
            }
            return next;
          });
        })
        .catch(() => {});
    }, 5000);

    return () => {
      cancelled = true;
      window.clearInterval(poll);
      if (channel && supabase) {
        supabase.removeChannel(channel);
      }
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [isSignedIn, activeRoomId]);

  const handleLoadEarlier = async () => {
    if (!activeRoomId || messages.length === 0 || loadingEarlier) return;
    setLoadingEarlier(true);
    try {
      const oldestId = messages[0].id;
      const older = await getChatMessages({ roomId: activeRoomId, beforeId: oldestId, limit: 40 });
      setHasEarlier(older.length >= 40);
      setMessages((prev) => mergeMessages(older, prev));
    } catch (err) {
      onNotify(String((err as Error)?.message ?? err), true);
    } finally {
      setLoadingEarlier(false);
    }
  };

  const handleSend = async () => {
    if (!activeRoomId || sending) return;
    const text = draftBody.trim();
    if (!text && !draftTrack) return;
    setSending(true);
    try {
      const created = await sendChatMessage({
        roomId: activeRoomId,
        body: text,
        track: draftTrack,
      });
      setMessages((prev) => mergeMessages(prev, [created]));
      setDraftBody('');
      setDraftTrack(null);
      scrollToBottom(true);
      onRefreshRooms();
    } catch (err) {
      onNotify(String((err as Error)?.message ?? err), true);
    } finally {
      setSending(false);
    }
  };

  const handleCreateGroup = async () => {
    if (!groupName.trim() || creatingGroup) return;
    setCreatingGroup(true);
    try {
      const roomId = await createChatGroup({
        name: groupName.trim(),
        subtitle: groupSub.trim(),
        memberIds: selectedMemberIds,
      });
      setShowNewGroup(false);
      setGroupName('');
      setGroupSub('');
      setSelectedMemberIds([]);
      await onRefreshRooms();
      onSelectRoom(roomId);
      onNotify('Group created.');
    } catch (err) {
      onNotify(String((err as Error)?.message ?? err), true);
    } finally {
      setCreatingGroup(false);
    }
  };

  const handleOpenDm = async (friendId: string) => {
    if (openingDmId) return;
    setOpeningDmId(friendId);
    try {
      const roomId = await openOrCreateDm(friendId);
      setShowNewDm(false);
      setDmQuery('');
      await onRefreshRooms();
      onSelectRoom(roomId);
    } catch (err) {
      onNotify(String((err as Error)?.message ?? err), true);
    } finally {
      setOpeningDmId(null);
    }
  };

  const openGroupInfo = () => {
    if (!activeRoom) return;
    setEditName(activeRoom.title);
    setEditSub(activeRoom.subtitle);
    setAddMemberIds([]);
    setConfirmLeave(false);
    setShowGroupInfo(true);
  };

  const handleSaveGroup = async () => {
    if (!activeRoom || !editName.trim() || savingGroup) return;
    setSavingGroup(true);
    try {
      await updateChatGroup(activeRoom.roomId, editName, editSub);
      await onRefreshRooms();
      onNotify('Group updated.');
    } catch (err) {
      onNotify(String((err as Error)?.message ?? err), true);
    } finally {
      setSavingGroup(false);
    }
  };

  const handleAddMembers = async () => {
    if (!activeRoom || addMemberIds.length === 0 || addingMembers) return;
    setAddingMembers(true);
    try {
      const count = await addChatGroupMembers(activeRoom.roomId, addMemberIds);
      setAddMemberIds([]);
      await onRefreshRooms();
      onNotify(count > 0 ? `Added ${count} member${count === 1 ? '' : 's'}.` : 'Members updated.');
    } catch (err) {
      onNotify(String((err as Error)?.message ?? err), true);
    } finally {
      setAddingMembers(false);
    }
  };

  const handleLeaveGroup = async () => {
    if (!activeRoom || leaving) return;
    setLeaving(true);
    try {
      await leaveChatGroup(activeRoom.roomId);
      setShowGroupInfo(false);
      setConfirmLeave(false);
      onSelectRoom(null);
      await onRefreshRooms();
      onNotify('Left group.');
    } catch (err) {
      onNotify(String((err as Error)?.message ?? err), true);
    } finally {
      setLeaving(false);
    }
  };

  if (!isSignedIn) {
    return (
      <>
        <header className="top-bar">
          <div>
            <h1>Chat</h1>
            <div className="top-bar-sub muted">sign in to message</div>
          </div>
        </header>
        <main className="content">
          <div className="card" style={{ padding: 22, gap: 12 }}>
            <MessageCircle size={20} color="var(--primary)" />
            <div className="col" style={{ gap: 6 }}>
              <h2 className="modal-title" style={{ fontSize: 19 }}>
                Share tracks in DMs & groups
              </h2>
              <p className="small muted" style={{ margin: 0, lineHeight: 1.55 }}>
                Sign in to start direct messages or create listening groups where everyone can send playable 30-second track cards.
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

  // ── Inside Conversation View ───────────────────────────────────────────────
  if (activeRoomId) {
    const isGroup = activeRoom?.kind === 'group';
    const liveMembers = (activeRoom?.members ?? []).filter((m) => m.isLive);
    const existingMemberIds = new Set((activeRoom?.members ?? []).map((m) => m.userId));
    const addableFriends = friends.filter((f) => !existingMemberIds.has(f.userId));

    return (
      <div className="chat-thread-shell">
        <header className="top-bar">
          <div className="row flex-1" style={{ gap: 10, minWidth: 0 }}>
            <button
              type="button"
              className="icon-btn bordered"
              onClick={() => onSelectRoom(null)}
              aria-label="Back to inbox"
            >
              <ArrowLeft size={16} />
            </button>
            <button
              type="button"
              className="col flex-1 chat-header-btn"
              onClick={() => {
                if (isGroup) openGroupInfo();
                else if (activeRoom?.peerUserId) onOpenProfile(activeRoom.peerUserId);
              }}
            >
              <span className="semibold truncate" style={{ fontSize: 16, letterSpacing: '-0.015em' }}>
                {activeRoom?.title ?? 'Conversation'}
              </span>
              <span className={`top-bar-sub ${liveMembers.length > 0 ? '' : 'muted'}`} style={{ marginTop: 0 }}>
                {isGroup ? (
                  <>
                    <span>{activeRoom?.memberCount ?? 0} members</span>
                    {activeRoom && activeRoom.liveCount > 0 && (
                      <>
                        <span>·</span>
                        <LiveSignalBars animating color="var(--primary)" height={8} />
                        <span>{activeRoom.liveCount} live</span>
                      </>
                    )}
                  </>
                ) : liveMembers.length > 0 ? (
                  <>
                    <LiveSignalBars animating color="var(--primary)" height={8} />
                    <span className="truncate">
                      {liveMembers[0].liveTrackTitle || 'listening live'}
                    </span>
                  </>
                ) : (
                  <span>{activeRoom?.peerUsername ? `@${activeRoom.peerUsername}` : 'direct message'}</span>
                )}
              </span>
            </button>
          </div>
          <div className="top-actions">
            {isGroup && (
              <button
                type="button"
                className="icon-btn bordered"
                onClick={openGroupInfo}
                aria-label="Group info"
              >
                <Info size={16} />
              </button>
            )}
          </div>
        </header>

        {/* Live Listening Strip for Groups */}
        {isGroup && liveMembers.length > 0 && (
          <div className="chat-live-strip" aria-label="Listening now in group">
            {liveMembers.map((m) => (
              <button
                key={m.userId}
                type="button"
                className="chat-live-pill"
                onClick={() => onOpenProfile(m.userId)}
              >
                <LiveSignalBars animating color="var(--primary)" height={8} />
                <span className="semibold">{m.displayName || m.username}</span>
                {m.liveTrackTitle && (
                  <span className="muted truncate" style={{ maxWidth: 130 }}>
                    {m.liveTrackTitle}
                  </span>
                )}
              </button>
            ))}
          </div>
        )}

        <main className="chat-messages-scroll">
          {hasEarlier && (
            <div style={{ display: 'flex', justifyContent: 'center', marginBottom: 8 }}>
              <button
                type="button"
                className="btn btn-secondary btn-sm"
                disabled={loadingEarlier}
                onClick={handleLoadEarlier}
              >
                {loadingEarlier && <Loader2 size={13} className="spin" />}
                Load earlier messages
              </button>
            </div>
          )}

          {msgsLoading && messages.length === 0 ? (
            <div className="chat-empty">
              <Loader2 size={20} className="spin" color="var(--text-tertiary)" />
            </div>
          ) : messages.length === 0 ? (
            <div className="chat-empty">
              <Music size={22} color="var(--primary)" />
              <div className="bold">Say hi or drop a track</div>
              <div className="small muted" style={{ maxWidth: 260, textAlign: 'center' }}>
                Tap the music note below to attach a playable 30-second track card.
              </div>
            </div>
          ) : (
            messages.map((msg, idx) => {
              const prev = idx > 0 ? messages[idx - 1] : null;
              const isMine = msg.senderId === currentUserId;
              const dateLabel = formatDateDivider(msg.createdAt);
              const prevDateLabel = prev ? formatDateDivider(prev.createdAt) : null;
              const showDate = dateLabel !== prevDateLabel;
              const showSender =
                isGroup
                && !isMine
                && (showDate || !prev || prev.senderId !== msg.senderId);
              const isGroupedNext =
                !showDate && Boolean(prev && prev.senderId === msg.senderId);
              const timeStr = new Date(msg.createdAt).toLocaleTimeString('en-US', {
                hour: '2-digit',
                minute: '2-digit',
                hour12: false,
              });

              return (
                <React.Fragment key={msg.id}>
                  {showDate && (
                    <div className="chat-date-divider">
                      <span>{dateLabel}</span>
                    </div>
                  )}
                  <div
                    className={`chat-msg-row ${isMine ? 'mine' : 'theirs'} ${isGroupedNext ? 'grouped' : ''}`}
                  >
                    {showSender && (
                      <button
                        type="button"
                        className="chat-sender-label"
                        onClick={() => onOpenProfile(msg.senderId)}
                      >
                        {msg.senderDisplayName || msg.senderUsername}
                      </button>
                    )}
                    <div className={`chat-bubble ${isMine ? 'mine' : 'theirs'} ${msg.track ? 'has-track' : ''}`}>
                      {msg.track && (
                        <EmbeddedTrackCard
                          track={msg.track}
                          previewKey={`chat_${msg.id}`}
                          previewState={previewState}
                          preferredPlatform={preferredPlatform}
                          onTogglePreview={onTogglePreview}
                          compact
                          tone={isMine ? 'sage' : 'elevated'}
                        />
                      )}
                      {msg.body && <div className="chat-bubble-text">{msg.body}</div>}
                      <div className="chat-bubble-meta">{timeStr}</div>
                    </div>
                  </div>
                </React.Fragment>
              );
            })
          )}
          <div ref={listEndRef} />
        </main>

        {/* Composer */}
        <div className="chat-composer-wrap">
          {draftTrack && (
            <div className="chat-draft-track">
              <div className="row flex-1" style={{ gap: 8, minWidth: 0 }}>
                <Music size={13} color="var(--primary)" style={{ flexShrink: 0 }} />
                <span className="small bold truncate">{draftTrack.title}</span>
                <span className="tiny muted truncate">— {draftTrack.artist}</span>
              </div>
              <button
                type="button"
                className="icon-btn sm"
                aria-label="Remove attached track"
                onClick={() => setDraftTrack(null)}
              >
                <X size={14} />
              </button>
            </div>
          )}
          <div className="chat-composer-bar">
            <button
              type="button"
              className={`icon-btn surface ${draftTrack ? 'active' : ''}`}
              aria-label="Attach a track"
              title="Attach track"
              onClick={() => setShowTrackPicker(true)}
            >
              <Music size={16} />
            </button>
            <input
              className="chat-composer-input"
              placeholder={draftTrack ? 'Add a note...' : 'Message...'}
              maxLength={1000}
              value={draftBody}
              onChange={(e) => setDraftBody(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === 'Enter' && !e.shiftKey) {
                  e.preventDefault();
                  handleSend();
                }
              }}
            />
            <button
              type="button"
              className="chat-send-btn"
              disabled={sending || (!draftBody.trim() && !draftTrack)}
              aria-label="Send message"
              onClick={handleSend}
            >
              {sending ? <Loader2 size={15} className="spin" /> : <Send size={15} />}
            </button>
          </div>
        </div>

        {showTrackPicker && (
          <TrackPickerModal
            title="Attach track"
            subtitle="Tap any song to attach a playable 30s card."
            archiveTracks={archiveTracks}
            favoriteTracks={favoriteTracks}
            nowPlayingTrack={nowPlayingTrack}
            onSelect={(track) => {
              setDraftTrack(track);
              setShowTrackPicker(false);
            }}
            onClose={() => setShowTrackPicker(false)}
          />
        )}

        {showGroupInfo && activeRoom && (
          <div className="modal-backdrop" onClick={() => setShowGroupInfo(false)}>
            <div
              className="modal-card modal-tall"
              role="dialog"
              aria-modal="true"
              aria-label="Group info"
              onClick={(e) => e.stopPropagation()}
            >
              <div className="row-between">
                <div className="col" style={{ gap: 2 }}>
                  <span className="mono-label tertiary">GROUP · {activeRoom.memberCount} MEMBERS</span>
                  <h3 className="modal-title">{activeRoom.title}</h3>
                </div>
                <button
                  type="button"
                  className="icon-btn surface"
                  aria-label="Close"
                  onClick={() => setShowGroupInfo(false)}
                >
                  <X size={16} />
                </button>
              </div>

              <div className="picker-scroll" style={{ gap: 14 }}>
                <div className="col" style={{ gap: 8 }}>
                  <span className="mono-label tertiary">DETAILS</span>
                  <input
                    className="input"
                    placeholder="Group name"
                    maxLength={48}
                    value={editName}
                    onChange={(e) => setEditName(e.target.value)}
                  />
                  <input
                    className="input"
                    placeholder="Vibe subtitle (optional)"
                    maxLength={80}
                    value={editSub}
                    onChange={(e) => setEditSub(e.target.value)}
                  />
                  <button
                    type="button"
                    className="btn btn-secondary btn-sm"
                    disabled={
                      savingGroup
                      || !editName.trim()
                      || (editName.trim() === activeRoom.title && editSub.trim() === activeRoom.subtitle)
                    }
                    onClick={handleSaveGroup}
                  >
                    {savingGroup && <Loader2 size={13} className="spin" />}
                    Save details
                  </button>
                </div>

                <div className="col" style={{ gap: 6 }}>
                  <span className="mono-label tertiary">MEMBERS</span>
                  {activeRoom.members.map((m) => (
                    <button
                      key={m.userId}
                      type="button"
                      className="picker-row"
                      onClick={() => {
                        setShowGroupInfo(false);
                        onOpenProfile(m.userId);
                      }}
                    >
                      <div className={`avatar ${m.isLive ? 'live' : 'primary'}`}>
                        {(m.displayName || m.username).slice(0, 1).toUpperCase()}
                      </div>
                      <div className="col flex-1" style={{ gap: 1, textAlign: 'left' }}>
                        <div className="row" style={{ gap: 6 }}>
                          <span className="small bold truncate">{m.displayName || m.username}</span>
                          {m.role === 'admin' && (
                            <span className="badge accent" style={{ fontSize: 8.5, padding: '1px 6px' }}>
                              ADMIN
                            </span>
                          )}
                        </div>
                        <span className="tiny muted truncate">
                          {m.isLive && m.liveTrackTitle
                            ? `Listening: ${m.liveTrackTitle}`
                            : `@${m.username}`}
                        </span>
                      </div>
                      {m.isLive && <LiveSignalBars animating color="var(--primary)" height={9} />}
                    </button>
                  ))}
                </div>

                {addableFriends.length > 0 && (
                  <div className="col" style={{ gap: 6 }}>
                    <span className="mono-label tertiary">ADD FRIENDS</span>
                    {addableFriends.map((f) => {
                      const checked = addMemberIds.includes(f.userId);
                      return (
                        <button
                          key={f.userId}
                          type="button"
                          className={`picker-row ${checked ? 'selected' : ''}`}
                          onClick={() =>
                            setAddMemberIds((prev) =>
                              checked ? prev.filter((id) => id !== f.userId) : [...prev, f.userId],
                            )
                          }
                        >
                          <div className="avatar primary">
                            {(f.displayName || f.username).slice(0, 1).toUpperCase()}
                          </div>
                          <div className="col flex-1" style={{ gap: 1, textAlign: 'left' }}>
                            <span className="small bold truncate">{f.displayName || f.username}</span>
                            <span className="tiny muted truncate">@{f.username}</span>
                          </div>
                          <span className={`picker-check ${checked ? 'selected' : ''}`}>
                            {checked ? <Check size={13} /> : <UserPlus size={13} />}
                          </span>
                        </button>
                      );
                    })}
                    {addMemberIds.length > 0 && (
                      <button
                        type="button"
                        className="btn btn-primary btn-sm"
                        disabled={addingMembers}
                        onClick={handleAddMembers}
                      >
                        {addingMembers && <Loader2 size={13} className="spin" />}
                        Add {addMemberIds.length} friend{addMemberIds.length === 1 ? '' : 's'}
                      </button>
                    )}
                  </div>
                )}

                <div style={{ paddingTop: 6 }}>
                  {confirmLeave ? (
                    <div className="card card-error" style={{ gap: 10 }}>
                      <span className="small" style={{ color: 'var(--error)' }}>
                        Leave “{activeRoom.title}”? You can be re-added later by a member.
                      </span>
                      <div className="row" style={{ justifyContent: 'flex-end' }}>
                        <button type="button" className="btn btn-ghost btn-sm" onClick={() => setConfirmLeave(false)}>
                          Cancel
                        </button>
                        <button
                          type="button"
                          className="btn btn-danger-solid btn-sm"
                          disabled={leaving}
                          onClick={handleLeaveGroup}
                        >
                          {leaving && <Loader2 size={13} className="spin" />}
                          Leave
                        </button>
                      </div>
                    </div>
                  ) : (
                    <button
                      type="button"
                      className="btn btn-outline btn-full"
                      style={{ color: 'var(--error)' }}
                      onClick={() => setConfirmLeave(true)}
                    >
                      <LogOut size={14} />
                      Leave group
                    </button>
                  )}
                </div>
              </div>
            </div>
          </div>
        )}
      </div>
    );
  }

  // ── Inbox View ─────────────────────────────────────────────────────────────
  const totalUnread = rooms.reduce((sum, r) => sum + r.unreadCount, 0);
  const groupCount = rooms.filter((r) => r.kind === 'group').length;
  const dmCount = rooms.filter((r) => r.kind === 'dm').length;
  const q = search.trim().toLowerCase();
  const filteredRooms = rooms.filter((r) => {
    if (kindFilter !== 'all' && r.kind !== kindFilter) return false;
    if (!q) return true;
    return (
      r.title.toLowerCase().includes(q)
      || r.subtitle.toLowerCase().includes(q)
      || r.lastMessagePreview.toLowerCase().includes(q)
      || (r.peerUsername ?? '').toLowerCase().includes(q)
    );
  });

  const filteredDmFriends = friends.filter((f) => {
    const dq = dmQuery.trim().toLowerCase();
    if (!dq) return true;
    return (
      (f.displayName ?? '').toLowerCase().includes(dq)
      || f.username.toLowerCase().includes(dq)
    );
  });

  const inboxBody = (
    <>
      <div className="input-wrap">
        <span className="input-icon-left"><Search size={15} /></span>
        <input
          className="input pill with-left with-right"
          placeholder="Search conversations..."
          value={search}
          onChange={(e) => setSearch(e.target.value)}
        />
        {search && (
          <button
            type="button"
            className="icon-btn sm input-icon-right"
            aria-label="Clear search"
            onClick={() => setSearch('')}
          >
            <X size={14} />
          </button>
        )}
      </div>

      {rooms.length > 0 && (
        <div className="flux-filter-row" role="tablist" aria-label="Filter conversations">
          <button
            type="button"
            role="tab"
            aria-selected={kindFilter === 'all'}
            className={`filter-pill ${kindFilter === 'all' ? 'active' : ''}`}
            onClick={() => setKindFilter('all')}
          >
            <span>All</span>
            <span className="seg-count">{rooms.length}</span>
          </button>
          <button
            type="button"
            role="tab"
            aria-selected={kindFilter === 'group'}
            className={`filter-pill ${kindFilter === 'group' ? 'active accent' : ''}`}
            onClick={() => setKindFilter('group')}
          >
            <span>Groups</span>
            <span className="seg-count">{groupCount}</span>
          </button>
          <button
            type="button"
            role="tab"
            aria-selected={kindFilter === 'dm'}
            className={`filter-pill ${kindFilter === 'dm' ? 'active' : ''}`}
            onClick={() => setKindFilter('dm')}
          >
            <span>DMs</span>
            <span className="seg-count">{dmCount}</span>
          </button>
        </div>
      )}

      {roomsLoading && rooms.length === 0 ? (
        <div className="card" style={{ padding: 36, alignItems: 'center', justifyContent: 'center' }}>
          <Loader2 size={22} className="spin" color="var(--primary)" />
        </div>
      ) : filteredRooms.length === 0 ? (
          <div className="card" style={{ padding: 22, gap: 12 }}>
            <MessageCircle size={20} color="var(--primary)" />
            <div className="col" style={{ gap: 4 }}>
              <div className="bold" style={{ fontSize: 16 }}>
                {q ? 'No conversations match' : 'No messages yet'}
              </div>
              <div className="small muted" style={{ lineHeight: 1.5 }}>
                {q
                  ? `Nothing found for "${search.trim()}".`
                  : 'Start a direct message with a friend or create a named group to share playable tracks together.'}
              </div>
            </div>
            {!q && (
              <div className="row" style={{ gap: 8 }}>
                <button
                  type="button"
                  className="btn btn-primary flex-1"
                  onClick={() => {
                    setDmQuery('');
                    setShowNewDm(true);
                  }}
                >
                  New message
                </button>
                <button
                  type="button"
                  className="btn btn-secondary flex-1"
                  onClick={() => {
                    setGroupName('');
                    setGroupSub('');
                    setSelectedMemberIds([]);
                    setShowNewGroup(true);
                  }}
                >
                  New group
                </button>
              </div>
            )}
          </div>
        ) : (
          filteredRooms.map((room) => (
            <button
              key={room.roomId}
              type="button"
              className="card card-clickable chat-room-card"
              onClick={() => onSelectRoom(room.roomId)}
            >
              <div className="row" style={{ gap: 12, width: '100%' }}>
                <div className={`avatar ${room.liveCount > 0 ? 'live' : room.kind === 'group' ? 'primary' : ''}`}>
                  {room.kind === 'group' ? (
                    <Users size={17} />
                  ) : (
                    room.title.slice(0, 1).toUpperCase()
                  )}
                </div>
                <div className="col flex-1" style={{ gap: 3, textAlign: 'left' }}>
                  <div className="row-between" style={{ gap: 8 }}>
                    <div className="row flex-1" style={{ gap: 6, minWidth: 0 }}>
                      <span className="semibold truncate" style={{ fontSize: 14.5 }}>{room.title}</span>
                      {room.liveCount > 0 && (
                        <LiveSignalBars animating color="var(--primary)" height={9} />
                      )}
                      {room.kind === 'group' && (
                        <span className="mono-meta tertiary" style={{ fontSize: 10 }}>
                          {room.memberCount}
                        </span>
                      )}
                    </div>
                    <span className="mono-meta tertiary" style={{ fontSize: 10.5, flexShrink: 0 }}>
                      {formatShortRelativeTime(room.lastMessageAt, nowMs)}
                    </span>
                  </div>
                  <div className="row-between" style={{ gap: 8 }}>
                    <span
                      className="small truncate flex-1"
                      style={{
                        fontSize: 12.5,
                        color: room.unreadCount > 0 ? 'var(--text)' : 'var(--text-muted)',
                      }}
                    >
                      {room.lastMessagePreview || room.subtitle || (room.kind === 'group' ? 'Group created' : 'Start chatting')}
                    </span>
                    {room.unreadCount > 0 && (
                      <span className="unread-pill">
                        {room.unreadCount > 99 ? '99+' : room.unreadCount}
                      </span>
                    )}
                  </div>
                </div>
              </div>
            </button>
          ))
        )}
    </>
  );

  return (
    <>
      {embedded ? (
        inboxBody
      ) : (
        <>
          <header className="top-bar">
            <div>
              <h1>Chat</h1>
              <div className={`top-bar-sub ${totalUnread > 0 ? '' : 'muted'}`}>
                {totalUnread > 0 ? `${totalUnread} unread` : `${rooms.length} conversations`}
              </div>
            </div>
            <div className="top-actions">
              <button
                type="button"
                className="icon-btn bordered"
                onClick={() => {
                  setDmQuery('');
                  setShowNewDm(true);
                }}
                aria-label="New direct message"
                title="New message"
              >
                <SquarePen size={15} />
              </button>
              <button
                type="button"
                className="btn btn-sage-soft btn-sm"
                onClick={() => {
                  setGroupName('');
                  setGroupSub('');
                  setSelectedMemberIds([]);
                  setShowNewGroup(true);
                }}
              >
                <Plus size={14} />
                Group
              </button>
              <button
                type="button"
                className="icon-btn bordered"
                onClick={() => onRefreshRooms()}
                aria-label="Refresh chats"
              >
                <RefreshCw size={15} className={roomsLoading ? 'spin' : ''} />
              </button>
            </div>
          </header>
          <main className="content">{inboxBody}</main>
        </>
      )}

      {/* New Group Modal */}
      {showNewGroup && (
        <div className="modal-backdrop" onClick={() => setShowNewGroup(false)}>
          <div
            className="modal-card modal-tall"
            role="dialog"
            aria-modal="true"
            aria-label="New group"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="row-between">
              <div className="col" style={{ gap: 2 }}>
                <span className="mono-label tertiary">LISTENING ROOM</span>
                <h3 className="modal-title">New group</h3>
              </div>
              <button type="button" className="icon-btn surface" aria-label="Close" onClick={() => setShowNewGroup(false)}>
                <X size={16} />
              </button>
            </div>
            <input
              className="input"
              placeholder="Group name"
              maxLength={48}
              value={groupName}
              onChange={(e) => setGroupName(e.target.value)}
            />
            <input
              className="input"
              placeholder="Vibe subtitle (optional)"
              maxLength={80}
              value={groupSub}
              onChange={(e) => setGroupSub(e.target.value)}
            />
            <div className="section-label muted" style={{ marginTop: 2 }}>
              SELECT FRIENDS · {selectedMemberIds.length}
            </div>
            <div className="picker-scroll">
              {friends.length === 0 ? (
                <div className="picker-empty">
                  <span className="small muted">Add friends first to invite them to a group.</span>
                </div>
              ) : (
                friends.map((f) => {
                  const checked = selectedMemberIds.includes(f.userId);
                  return (
                    <button
                      key={f.userId}
                      type="button"
                      className={`picker-row ${checked ? 'selected' : ''}`}
                      onClick={() =>
                        setSelectedMemberIds((prev) =>
                          checked ? prev.filter((id) => id !== f.userId) : [...prev, f.userId],
                        )
                      }
                    >
                      <div className="avatar primary">
                        {(f.displayName || f.username).slice(0, 1).toUpperCase()}
                      </div>
                      <div className="col flex-1" style={{ gap: 1, textAlign: 'left' }}>
                        <span className="small bold truncate">{f.displayName || f.username}</span>
                        <span className="tiny muted truncate">@{f.username}</span>
                      </div>
                      <span className={`picker-check ${checked ? 'selected' : ''}`}>
                        {checked ? <Check size={13} /> : <Plus size={13} />}
                      </span>
                    </button>
                  );
                })
              )}
            </div>
            <button
              type="button"
              className="btn btn-primary btn-full"
              disabled={creatingGroup || !groupName.trim()}
              onClick={handleCreateGroup}
            >
              {creatingGroup && <Loader2 size={14} className="spin" />}
              Create group
            </button>
          </div>
        </div>
      )}

      {/* New Message (DM Picker) Modal */}
      {showNewDm && (
        <div className="modal-backdrop" onClick={() => setShowNewDm(false)}>
          <div
            className="modal-card modal-tall"
            role="dialog"
            aria-modal="true"
            aria-label="New message"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="row-between">
              <div className="col" style={{ gap: 2 }}>
                <span className="mono-label tertiary">DIRECT MESSAGE</span>
                <h3 className="modal-title">New message</h3>
              </div>
              <button type="button" className="icon-btn surface" aria-label="Close" onClick={() => setShowNewDm(false)}>
                <X size={16} />
              </button>
            </div>
            <div className="input-wrap">
              <span className="input-icon-left"><Search size={14} /></span>
              <input
                className="input pill with-left"
                placeholder="Search friends..."
                value={dmQuery}
                onChange={(e) => setDmQuery(e.target.value)}
              />
            </div>
            <div className="picker-scroll">
              {filteredDmFriends.length === 0 ? (
                <div className="picker-empty">
                  <span className="small muted">
                    {friends.length === 0 ? 'Add friends to start messaging.' : 'No friends match your search.'}
                  </span>
                </div>
              ) : (
                filteredDmFriends.map((f) => (
                  <button
                    key={f.userId}
                    type="button"
                    className="picker-row"
                    disabled={openingDmId !== null}
                    onClick={() => handleOpenDm(f.userId)}
                  >
                    <div className="avatar primary">
                      {(f.displayName || f.username).slice(0, 1).toUpperCase()}
                    </div>
                    <div className="col flex-1" style={{ gap: 1, textAlign: 'left' }}>
                      <span className="small bold truncate">{f.displayName || f.username}</span>
                      <span className="tiny muted truncate">@{f.username}</span>
                    </div>
                    <span className="picker-check">
                      {openingDmId === f.userId ? (
                        <Loader2 size={13} className="spin" />
                      ) : (
                        <MessageCircle size={13} />
                      )}
                    </span>
                  </button>
                ))
              )}
            </div>
          </div>
        </div>
      )}
    </>
  );
};
