import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  getUsers,
  getConversations,
  getChatThread,
  sendChatMessage,
  setDisappearingTimer,
} from '../services/api';
import ResourceSlashInput from '../components/ResourceSlashInput';
import TaggedResourcePills from '../components/TaggedResourcePills';
import '../styles/NewModules.css';

const DISAPPEAR_OPTIONS = [
  { label: 'Disappearing: Off', value: '' },
  { label: 'Disappearing: 1 min', value: '60' },
  { label: 'Disappearing: 1 hr', value: '3600' },
  { label: 'Disappearing: 24 hrs', value: '86400' },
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

  const bottomRef = useRef(null);
  const emojiWrapRef = useRef(null);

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
    if (!selectedPeer?.id) return undefined;
    loadThread(selectedPeer.id);
    const id = window.setInterval(() => {
      loadThread(selectedPeer.id);
      loadSidebar();
    }, 3000);
    return () => window.clearInterval(id);
  }, [selectedPeer?.id, loadThread, loadSidebar]);

  useEffect(() => {
    bottomRef.current?.scrollIntoView({ behavior: 'smooth' });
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

  async function handleSend() {
    if (!selectedPeer || sending) return;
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
    } catch (err) {
      setError(err.message || 'Unable to send message.');
    } finally {
      setSending(false);
    }
  }

  async function handleDisappearingChange(e) {
    if (!selectedPeer) return;
    const raw = e.target.value;
    const seconds = raw ? Number(raw) : 0;
    try {
      await setDisappearingTimer(selectedPeer.id, seconds);
      await loadThread(selectedPeer.id);
    } catch (err) {
      setError(err.message || 'Unable to update disappearing messages setting.');
    }
  }

  function insertEmoji(emoji) {
    setDraft((prev) => `${prev}${emoji}`);
  }

  return (
    <main className="dc-page">
      <div className="dc-page-head">
        <div>
          <span className="dc-eyebrow">DIRECT MESSAGES</span>
          <h1>Chat</h1>
          <p>Message any user, toggle disappearing messages, send emojis, and type / to tag resources.</p>
        </div>
      </div>

      {error && <div className="dc-error" style={{ marginBottom: 14 }}>{error}</div>}

      <section className={`dc-card chat-shell${selectedPeer ? ' has-active' : ''}`}>
        <aside className="chat-sidebar">
          <div className="chat-sidebar-head">
            <strong>Chats</strong>
            <small style={{ color: '#525252', fontSize: 12 }}>{contactEntries.length} users</small>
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
                    }}
                  >
                    <span className="chat-avatar">{initials}</span>
                    <div className="chat-user-meta">
                      <div className="chat-user-top">
                        <strong>{user.name}</strong>
                        {conv?.lastMessageAt && (
                          <span className="chat-user-time">{formatTime(conv.lastMessageAt)}</span>
                        )}
                      </div>
                      <small>
                        {conv?.lastMessage
                          ? conv.lastMessage
                          : user.campus || user.email}
                      </small>
                    </div>
                  </button>
                );
              })
            ) : (
              <p style={{ padding: 14, color: '#525252', fontSize: 13 }}>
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
                    ← Back
                  </button>
                  <span className="chat-avatar">
                    {(selectedPeer.name || 'U').charAt(0).toUpperCase()}
                  </span>
                  <div style={{ minWidth: 0 }}>
                    <strong style={{ display: 'block', fontSize: 15, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
                      {selectedPeer.name}
                    </strong>
                    <small style={{ color: '#525252', fontSize: 12 }}>
                      {selectedPeer.email}
                    </small>
                  </div>
                </div>

                <div className="chat-disappear-bar">
                  <span aria-hidden="true">⏱</span>
                  <select
                    aria-label="Disappearing messages timer"
                    value={thread?.disappearAfterSeconds ? String(thread.disappearAfterSeconds) : ''}
                    onChange={handleDisappearingChange}
                  >
                    {DISAPPEAR_OPTIONS.map((opt) => (
                      <option key={opt.label} value={opt.value}>
                        {opt.label}
                      </option>
                    ))}
                  </select>
                </div>
              </div>

              <div className="chat-messages">
                {thread?.messages?.length ? (
                  thread.messages.map((msg) => (
                    <article
                      key={msg.id}
                      className={`chat-bubble${msg.mine ? ' mine' : ''}`}
                    >
                      <p>{msg.content}</p>
                      <TaggedResourcePills resources={msg.taggedResources} />
                      <div className="chat-bubble-meta">
                        {msg.expiresAt && <span>⏱ disappearing</span>}
                        <span>{formatTime(msg.createdAt)}</span>
                      </div>
                    </article>
                  ))
                ) : (
                  <div className="chat-empty-state">
                    <div>
                      <strong>Start chatting with {selectedPeer.name}</strong>
                      <p style={{ marginTop: 6, fontSize: 13 }}>
                        Use 😊 for emojis or type <code>/</code> to tag and share any uploaded resource.
                      </p>
                    </div>
                  </div>
                )}
                <div ref={bottomRef} />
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
                  placeholder="Type a message or / to tag a resource..."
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
          ) : (
            <div className="chat-empty-state">
              <div>
                <strong>Select a contact to start chatting</strong>
                <p style={{ marginTop: 6, fontSize: 13 }}>
                  Supports emojis, disappearing messages, and <code>/</code> resource tagging.
                </p>
              </div>
            </div>
          )}
        </div>
      </section>
    </main>
  );
}
