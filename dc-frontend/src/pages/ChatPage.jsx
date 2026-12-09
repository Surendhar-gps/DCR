import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { ArrowLeft, ArrowUp } from 'lucide-react';
import {
  getUsers,
  getConversations,
  getChatThread,
  sendChatMessage,
  editChatMessage,
  deleteChatMessage,
  setDisappearingTimer,
  lockChat,
  verifyChatLock,
  removeChatLock,
} from '../services/api';
import { useToast } from '../context/ToastContext';
import { useAuth } from '../context/AuthContext';
import ResourceSlashInput from '../components/ResourceSlashInput';
import TaggedResourcePills from '../components/TaggedResourcePills';
import Avatar from '../components/Avatar';
import { useAutoRefresh } from '../hooks/useAutoRefresh';
import '../styles/NewModules.css';

const DISAPPEAR_OPTIONS = [
  { label: 'Off', value: '' },
  { label: '1 min', value: '60' },
  { label: '1 hr', value: '3600' },
  { label: '24 hrs', value: '86400' },
];

const EMOJI_CATEGORIES = [
  {
    name: 'Smileys',
    emojis: ['😀', '😄', '😁', '😂', '🤣', '😊', '🙂', '😉', '😍', '🥳', '😎', '🤔', '😅', '😭', '😴', '🤯'],
  },
  {
    name: 'Gestures',
    emojis: ['👍', '👎', '👏', '🙌', '🤝', '🙏', '✌️', '🤞', '👌', '💪', '👋', '🫡', '✍️', '☝️', '👀', '💯'],
  },
  {
    name: 'Study',
    emojis: ['📚', '📖', '📝', '💻', '🧠', '📄', '📎', '📌', '⏰', '🔔', '✅', '🎯', '🚀', '💡', '🔥', '⭐'],
  },
  {
    name: 'Symbols',
    emojis: ['❤️', '🖤', '🤍', '✨', '⚡', '🎉', '🏆', '📣', '💬', '❓', '❗', '✔️', '❌', '🔒', '⏱️', '📅'],
  },
];

function formatTime(value) {
  if (!value) return '';
  const d = new Date(value);
  if (Number.isNaN(d.getTime())) return '';
  return d.toLocaleTimeString('en-IN', { hour: '2-digit', minute: '2-digit' });
}

export default function ChatPage() {
  const { user: currentUser } = useAuth();
  const toast = useToast();
  const [users, setUsers] = useState([]);
  const [conversations, setConversations] = useState([]);
  const [search, setSearch] = useState('');
  const [selectedPeer, setSelectedPeer] = useState(null);
  const [thread, setThread] = useState(null);
  const [draft, setDraft] = useState('');
  const [taggedResources, setTaggedResources] = useState([]);
  const [sending, setSending] = useState(false);
  const [emojiOpen, setEmojiOpen] = useState(false);
  const [emojiCatIndex, setEmojiCatIndex] = useState(0);
  const [error, setError] = useState('');

  // Message editing
  const [editingMsg, setEditingMsg] = useState(null);
  const [editDraft, setEditDraft] = useState('');

  // Instagram-style drag-up for disappearing messages
  const [pullDistance, setPullDistance] = useState(0);
  const dragStartYRef = useRef(null);

  // Per-chat lock (session unlocked map + modal state)
  const [sessionUnlockedIds, setSessionUnlockedIds] = useState({});
  const [pinAttempt, setPinAttempt] = useState('');
  const [pinError, setPinError] = useState('');
  const [lockModalMode, setLockModalMode] = useState(null); // 'set' | 'remove' | null
  const [lockModalPin, setLockModalPin] = useState('');

  const messagesContainerRef = useRef(null);
  const emojiWrapRef = useRef(null);
  const prevMsgCountRef = useRef(0);

  const loadSidebar = useCallback(async () => {
    try {
      const [userList, convList] = await Promise.all([getUsers(), getConversations()]);
      setUsers(Array.isArray(userList) ? userList : []);
      setConversations(Array.isArray(convList) ? convList : []);
    } catch (err) {
      setError(err.message || 'Unable to load contacts.');
    }
  }, []);

  const loadThread = useCallback(async (peerId) => {
    if (!peerId) return;
    try {
      const data = await getChatThread(peerId);
      setThread(data);
    } catch (err) {
      setError(err.message || 'Unable to load messages.');
    }
  }, []);

  useEffect(() => {
    loadSidebar();
  }, [loadSidebar]);

  useEffect(() => {
    if (!selectedPeer?.id) return;
    prevMsgCountRef.current = 0;
    loadThread(selectedPeer.id);
  }, [selectedPeer?.id, loadThread]);

  useAutoRefresh(
    () => {
      loadSidebar();
      if (selectedPeer?.id) loadThread(selectedPeer.id);
    },
    { intervalMs: selectedPeer?.id ? 3000 : 6000, scopes: ['chat'] }
  );

  // Scroll ONLY the inner .chat-messages container (never the outer window!)
  useEffect(() => {
    const count = thread?.messages?.length || 0;
    if (messagesContainerRef.current && count !== prevMsgCountRef.current) {
      messagesContainerRef.current.scrollTop = messagesContainerRef.current.scrollHeight;
      prevMsgCountRef.current = count;
    }
  }, [thread?.messages?.length]);

  useEffect(() => {
    function handleOutside(e) {
      if (emojiWrapRef.current && !emojiWrapRef.current.contains(e.target)) {
        setEmojiOpen(false);
      }
    }
    document.addEventListener('mousedown', handleOutside);
    return () => document.removeEventListener('mousedown', handleOutside);
  }, []);

  const contactEntries = useMemo(() => {
    const convByPeer = new Map(conversations.map((c) => [c.peer?.id, c]));
    const q = search.trim().toLowerCase();

    const merged = users.map((u) => ({
      user: u,
      conv: convByPeer.get(u.id) || null,
    }));

    merged.sort((a, b) => {
      const ta = a.conv?.lastMessageAt ? new Date(a.conv.lastMessageAt).getTime() : 0;
      const tb = b.conv?.lastMessageAt ? new Date(b.conv.lastMessageAt).getTime() : 0;
      if (tb !== ta) return tb - ta;
      return (a.user.name || '').localeCompare(b.user.name || '');
    });

    if (!q) return merged;
    return merged.filter(({ user }) =>
      [user.name, user.email, user.campus]
        .filter(Boolean)
        .join(' ')
        .toLowerCase()
        .includes(q)
    );
  }, [users, conversations, search]);

  const isLockedForSession = Boolean(
    selectedPeer &&
    thread?.locked &&
    !sessionUnlockedIds[selectedPeer.id]
  );

  async function handleSend() {
    if (!selectedPeer || sending || isLockedForSession) return;
    if (!draft.trim() && taggedResources.length === 0) return;

    try {
      setSending(true);
      setEmojiOpen(false);
      setError('');
      await sendChatMessage({
        recipientId: selectedPeer.id,
        content: draft.trim(),
        taggedResourceIds: taggedResources.map((r) => r.id),
      });
      setDraft('');
      setTaggedResources([]);
      await Promise.all([loadThread(selectedPeer.id), loadSidebar()]);
      if (messagesContainerRef.current) {
        messagesContainerRef.current.scrollTop = messagesContainerRef.current.scrollHeight;
      }
    } catch (err) {
      setError(err.message || 'Unable to send message.');
    } finally {
      setSending(false);
    }
  }

  async function handleSaveEdit(e) {
    e.preventDefault();
    if (!editingMsg || !editDraft.trim()) return;
    try {
      setError('');
      await editChatMessage(editingMsg.id, editDraft.trim());
      setEditingMsg(null);
      setEditDraft('');
      await Promise.all([loadThread(selectedPeer.id), loadSidebar()]);
    } catch (err) {
      setError(err.message || 'Could not edit message.');
    }
  }

  async function handleDeleteMessage(msgId) {
    if (!window.confirm('Delete this message?')) return;
    try {
      setError('');
      await deleteChatMessage(msgId);
      await Promise.all([loadThread(selectedPeer.id), loadSidebar()]);
      toast.success('Message deleted.');
    } catch (err) {
      const msg = err.message || 'Could not delete message.';
      setError(msg);
      toast.error(msg);
    }
  }

  async function toggleDisappearing(secondsOverride) {
    if (!selectedPeer) return;
    const isCurrentlyOn = Boolean(thread?.disappearAfterSeconds);
    const nextSeconds =
      secondsOverride !== undefined
        ? secondsOverride
        : isCurrentlyOn
          ? 0
          : 3600;
    try {
      await setDisappearingTimer(selectedPeer.id, nextSeconds);
      await loadThread(selectedPeer.id);
    } catch (err) {
      setError(err.message || 'Unable to update disappearing mode.');
    }
  }

  // Instagram-style drag up from bottom handle
  function onPullPointerDown(e) {
    dragStartYRef.current = e.clientY;
    setPullDistance(0);
    e.currentTarget.setPointerCapture?.(e.pointerId);
  }

  function onPullPointerMove(e) {
    if (dragStartYRef.current === null) return;
    const delta = Math.max(0, dragStartYRef.current - e.clientY);
    setPullDistance(Math.min(delta, 90));
  }

  function onPullPointerUp() {
    if (dragStartYRef.current === null) return;
    const draggedUp = pullDistance >= 38;
    dragStartYRef.current = null;
    setPullDistance(0);
    if (draggedUp) {
      toggleDisappearing();
    }
  }

  async function handleVerifyPin(e) {
    e.preventDefault();
    if (!selectedPeer || !pinAttempt.trim()) return;
    try {
      setPinError('');
      await verifyChatLock(selectedPeer.id, pinAttempt.trim());
      setSessionUnlockedIds((prev) => ({ ...prev, [selectedPeer.id]: true }));
      setPinAttempt('');
    } catch (err) {
      setPinError(err.message || 'Incorrect PIN');
    }
  }

  async function handleSubmitLockModal(e) {
    e.preventDefault();
    if (!selectedPeer || !lockModalPin.trim()) return;
    try {
      setError('');
      if (lockModalMode === 'set') {
        await lockChat(selectedPeer.id, lockModalPin.trim());
        setSessionUnlockedIds((prev) => ({ ...prev, [selectedPeer.id]: false }));
      } else if (lockModalMode === 'remove') {
        await removeChatLock(selectedPeer.id, lockModalPin.trim());
      }
      setLockModalMode(null);
      setLockModalPin('');
      await Promise.all([loadThread(selectedPeer.id), loadSidebar()]);
    } catch (err) {
      setError(err.message || 'Could not update chat lock.');
    }
  }

  function insertEmoji(emoji) {
    setDraft((prev) => `${prev}${emoji}`);
  }

  const vanishActive = Boolean(thread?.disappearAfterSeconds);

  return (
    <main className="dc-page">
      <div className="dc-page-head">
        <div>
          <span className="dc-eyebrow">D- OFFICE MESSENGER</span>
          <h1>Chat</h1>
          <p>WhatsApp-style messaging with edit/delete, emojis, single-chat lock, and drag-up disappearing mode.</p>
        </div>
      </div>

      {error && <div className="dc-error" style={{ marginBottom: 14 }}>{error}</div>}

      <section className={`dc-card chat-shell${selectedPeer ? ' has-active' : ''}${vanishActive ? ' vanish-on' : ''}`}>
        <aside className="chat-sidebar">
          <div className="chat-sidebar-head">
            <strong>Chats</strong>
            <small style={{ color: '#525252', fontSize: 12.5 }}>{contactEntries.length} users</small>
          </div>

          <div className="chat-sidebar-search">
            <input
              className="dc-input"
              type="search"
              placeholder="Search or start new chat..."
              value={search}
              onChange={(e) => setSearch(e.target.value)}
            />
          </div>

          <div className="chat-user-list">
            {contactEntries.length ? (
              contactEntries.map(({ user, conv }) => {
                const active = selectedPeer?.id === user.id;
                const initials = (user.name || 'U').charAt(0).toUpperCase();
                return (
                  <button
                    key={user.id}
                    type="button"
                    className={`chat-user-item${active ? ' active' : ''}`}
                    onClick={() => {
                      setSelectedPeer(user);
                      setEmojiOpen(false);
                      setEditingMsg(null);
                      setPinAttempt('');
                      setPinError('');
                    }}
                  >
                    <Avatar src={user.avatarUrl} name={user.name} size={40} />
                    <div className="chat-user-meta">
                      <div className="chat-user-top">
                        <strong>
                          {conv?.locked ? '🔒 ' : ''}
                          {user.name}
                        </strong>
                        {conv?.lastMessageAt && (
                          <span className="chat-user-time">{formatTime(conv.lastMessageAt)}</span>
                        )}
                      </div>
                      <small>
                        {conv?.locked
                          ? 'Locked chat'
                          : conv?.lastMessage || user.campus || user.email}
                      </small>
                    </div>
                  </button>
                );
              })
            ) : (
              <p style={{ padding: 14, color: '#525252', fontSize: 13.5 }}>
                No other users found.
              </p>
            )}
          </div>
        </aside>

        <div className="chat-main">
          {selectedPeer ? (
            <>
              <div className="chat-header">
                <div className="chat-header-peer">
                  <button
                    type="button"
                    className="chat-back-btn"
                    onClick={() => setSelectedPeer(null)}
                    aria-label="Back to chats"
                  >
                    <ArrowLeft size={16} />
                    <span>Back</span>
                  </button>
                  <Avatar src={selectedPeer.avatarUrl} name={selectedPeer.name} size={38} />
                  <div style={{ minWidth: 0 }}>
                    <strong style={{ display: 'block', fontSize: 16, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
                      {selectedPeer.name}
                    </strong>
                    <small style={{ color: '#525252', fontSize: 12.5 }}>
                      {vanishActive ? '⏱ Disappearing Mode Active' : selectedPeer.email}
                    </small>
                  </div>
                </div>

                <div className="chat-header-controls">
                  {thread?.locked ? (
                    <>
                      {!isLockedForSession && (
                        <button
                          type="button"
                          className="dc-btn-secondary"
                          style={{ padding: '6px 11px', fontSize: 12.5 }}
                          onClick={() =>
                            setSessionUnlockedIds((prev) => ({ ...prev, [selectedPeer.id]: false }))
                          }
                        >
                          🔒 Lock Now
                        </button>
                      )}
                      <button
                        type="button"
                        className="dc-btn-secondary"
                        style={{ padding: '6px 11px', fontSize: 12.5 }}
                        onClick={() => {
                          setLockModalMode('remove');
                          setLockModalPin('');
                        }}
                      >
                        🔓 Remove Lock
                      </button>
                    </>
                  ) : (
                    <button
                      type="button"
                      className="dc-btn-secondary"
                      style={{ padding: '6px 11px', fontSize: 12.5 }}
                      onClick={() => {
                        setLockModalMode('set');
                        setLockModalPin('');
                      }}
                    >
                      🔒 Lock Chat
                    </button>
                  )}

                  {!isLockedForSession && (
                    <div className="chat-disappear-bar">
                      <select
                        aria-label="Disappearing messages timer"
                        value={thread?.disappearAfterSeconds ? String(thread.disappearAfterSeconds) : ''}
                        onChange={(e) => toggleDisappearing(e.target.value ? Number(e.target.value) : 0)}
                      >
                        {DISAPPEAR_OPTIONS.map((opt) => (
                          <option key={opt.label} value={opt.value}>
                            ⏱ {opt.label}
                          </option>
                        ))}
                      </select>
                    </div>
                  )}
                </div>
              </div>

              {isLockedForSession ? (
                <div className="chat-lock-gate">
                  <form className="dc-card chat-lock-card" onSubmit={handleVerifyPin}>
                    <div className="chat-lock-icon" aria-hidden="true">🔒</div>
                    <h3>Chat Locked</h3>
                    <p>Enter your PIN to view messages with {selectedPeer.name}.</p>
                    <input
                      className="dc-input"
                      type="password"
                      placeholder="Enter chat PIN"
                      value={pinAttempt}
                      onChange={(e) => setPinAttempt(e.target.value)}
                      autoFocus
                      required
                    />
                    {pinError && <div className="dc-error">{pinError}</div>}
                    <button type="submit" className="dc-btn-primary">
                      Unlock Chat
                    </button>
                  </form>
                </div>
              ) : (
                <>
                  <div className="chat-messages" ref={messagesContainerRef}>
                    {thread?.messages?.length ? (
                      thread.messages.map((msg) => (
                        <article
                          key={msg.id}
                          className={`chat-bubble${msg.mine ? ' mine' : ''}`}
                        >
                          {editingMsg?.id === msg.id ? (
                            <form className="chat-inline-edit" onSubmit={handleSaveEdit}>
                              <input
                                className="dc-input"
                                value={editDraft}
                                onChange={(e) => setEditDraft(e.target.value)}
                                autoFocus
                              />
                              <div className="chat-inline-edit-actions">
                                <button type="submit" className="dc-btn-secondary">Save</button>
                                <button
                                  type="button"
                                  className="dc-btn-secondary"
                                  onClick={() => setEditingMsg(null)}
                                >
                                  Cancel
                                </button>
                              </div>
                            </form>
                          ) : (
                            <>
                              <p>{msg.content}</p>
                              <TaggedResourcePills resources={msg.taggedResources} />
                              <div className="chat-bubble-meta">
                                <Avatar
                                  src={msg.mine ? currentUser?.profileImage : selectedPeer.avatarUrl}
                                  name={msg.senderName}
                                  size={18}
                                />
                                {msg.editedAt && <span>edited</span>}
                                {msg.expiresAt && <span>⏱ vanishing</span>}
                                <span>{formatTime(msg.createdAt)}</span>
                                {msg.mine && (
                                  <span className="chat-msg-actions">
                                    <button
                                      type="button"
                                      onClick={() => {
                                        setEditingMsg(msg);
                                        setEditDraft(msg.content);
                                      }}
                                      title="Edit message"
                                      aria-label="Edit message"
                                    >
                                      ✎
                                    </button>
                                    <button
                                      type="button"
                                      onClick={() => handleDeleteMessage(msg.id)}
                                      title="Delete message"
                                      aria-label="Delete message"
                                    >
                                      🗑
                                    </button>
                                  </span>
                                )}
                              </div>
                            </>
                          )}
                        </article>
                      ))
                    ) : (
                      <div className="chat-empty-state">
                        <div>
                          <strong>Start chatting with {selectedPeer.name}</strong>
                          <p style={{ marginTop: 6, fontSize: 14 }}>
                            Use 😊 for emojis, type <code>/</code> to list resources, or drag up from the bar below for Vanish Mode.
                          </p>
                        </div>
                      </div>
                    )}
                  </div>

                  {/* Instagram-style Drag Up from Bottom to Toggle Disappearing Messages */}
                  <div
                    className={`vanish-pull-bar${vanishActive ? ' active' : ''}${pullDistance >= 38 ? ' ready' : ''}`}
                    style={{ transform: pullDistance ? `translateY(-${Math.round(pullDistance * 0.25)}px)` : undefined }}
                    onPointerDown={onPullPointerDown}
                    onPointerMove={onPullPointerMove}
                    onPointerUp={onPullPointerUp}
                    onPointerCancel={() => {
                      dragStartYRef.current = null;
                      setPullDistance(0);
                    }}
                    onClick={() => toggleDisappearing()}
                    role="button"
                    tabIndex={0}
                    onKeyDown={(e) => {
                      if (e.key === 'Enter' || e.key === ' ') {
                        e.preventDefault();
                        toggleDisappearing();
                      }
                    }}
                    title="Drag up or tap to toggle disappearing messages"
                  >
                    <span className="vanish-pill" />
                    <span>
                      {pullDistance >= 38 ? (
                        vanishActive
                          ? 'Release to turn OFF Disappearing Mode'
                          : 'Release to turn ON Disappearing Mode (1 hr)'
                      ) : vanishActive ? (
                        '⏱ Disappearing Mode ON — Drag up or tap to turn OFF'
                      ) : (
                        <span style={{ display: 'inline-flex', alignItems: 'center', gap: 5 }}>
                          <ArrowUp size={14} /> Drag up from bottom or tap to turn ON Disappearing Mode
                        </span>
                      )}
                    </span>
                  </div>

                  <div className="chat-composer" ref={emojiWrapRef}>
                    {emojiOpen && (
                      <div className="emoji-popover" role="dialog" aria-label="Emoji picker">
                        <div className="emoji-tabs">
                          {EMOJI_CATEGORIES.map((cat, idx) => (
                            <button
                              key={cat.name}
                              type="button"
                              className={`emoji-tab${emojiCatIndex === idx ? ' active' : ''}`}
                              onClick={() => setEmojiCatIndex(idx)}
                            >
                              {cat.name}
                            </button>
                          ))}
                        </div>
                        <div className="emoji-grid">
                          {EMOJI_CATEGORIES[emojiCatIndex].emojis.map((em) => (
                            <button
                              key={em}
                              type="button"
                              className="emoji-cell"
                              onClick={() => insertEmoji(em)}
                              aria-label={`Insert ${em}`}
                            >
                              {em}
                            </button>
                          ))}
                        </div>
                      </div>
                    )}

                    <button
                      type="button"
                      className="chat-emoji-btn"
                      onClick={() => setEmojiOpen((v) => !v)}
                      aria-label="Open emoji picker"
                      title="Emojis"
                    >
                      😊
                    </button>

                    <ResourceSlashInput
                      value={draft}
                      onChange={setDraft}
                      taggedResources={taggedResources}
                      onTagResource={(res) => setTaggedResources((prev) => [...prev, res])}
                      onUntagResource={(id) =>
                        setTaggedResources((prev) => prev.filter((r) => r.id !== id))
                      }
                      onSubmit={handleSend}
                      placeholder="Type a message or / to list resources..."
                      disabled={sending}
                    />

                    <button
                      type="button"
                      className="dc-btn-primary"
                      onClick={handleSend}
                      disabled={sending || (!draft.trim() && taggedResources.length === 0)}
                    >
                      {sending ? '...' : 'Send'}
                    </button>
                  </div>
                </>
              )}
            </>
          ) : (
            <div className="chat-empty-state">
              <div>
                <strong>Select a contact to start chatting</strong>
                <p style={{ marginTop: 6, fontSize: 14 }}>
                  Supports edit & delete, emojis, single-chat PIN lock, disappearing mode, and <code>/</code> resource tagging.
                </p>
              </div>
            </div>
          )}
        </div>
      </section>

      {lockModalMode && (
        <div
          className="dc-modal-backdrop"
          role="presentation"
          onMouseDown={(e) => {
            if (e.target === e.currentTarget) setLockModalMode(null);
          }}
        >
          <form className="dc-card dc-modal-card" onSubmit={handleSubmitLockModal}>
            <h3>{lockModalMode === 'set' ? 'Lock This Chat' : 'Remove Chat Lock'}</h3>
            <p>
              {lockModalMode === 'set'
                ? `Set a 4–12 character PIN to lock your chat with ${selectedPeer?.name}.`
                : 'Enter your current chat PIN to remove the lock.'}
            </p>
            <input
              className="dc-input"
              type="password"
              minLength={4}
              maxLength={12}
              placeholder="Enter 4–12 character PIN"
              value={lockModalPin}
              onChange={(e) => setLockModalPin(e.target.value)}
              autoFocus
              required
            />
            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 10, marginTop: 6 }}>
              <button
                type="button"
                className="dc-btn-secondary"
                onClick={() => setLockModalMode(null)}
              >
                Cancel
              </button>
              <button type="submit" className="dc-btn-primary">
                {lockModalMode === 'set' ? 'Lock Chat' : 'Remove Lock'}
              </button>
            </div>
          </form>
        </div>
      )}
    </main>
  );
}
