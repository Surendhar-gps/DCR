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
  { label: 'Disappearing: 1 minute', value: '60' },
  { label: 'Disappearing: 1 hour', value: '3600' },
  { label: 'Disappearing: 24 hours', value: '86400' },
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
  const [error, setError] = useState('');
  const bottomRef = useRef(null);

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

  return (
    <main className="dc-page">
      <div className="dc-page-head">
        <div>
          <span className="dc-eyebrow">DIRECT MESSAGES</span>
          <h1>Chat</h1>
          <p>Message any user, enable disappearing messages, and type / to tag resources.</p>
        </div>
      </div>

      {error && <div className="dc-error" style={{ marginBottom: 14 }}>{error}</div>}

      <section className="dc-card chat-shell">
        <aside className="chat-sidebar">
          <div className="chat-sidebar-search">
            <input
              className="dc-input"
              type="search"
              placeholder="Search users..."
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
                    onClick={() => setSelectedPeer(user)}
                  >
                    <span className="chat-avatar">{initials}</span>
                    <div className="chat-user-meta">
                      <strong>{user.name}</strong>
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
              <p style={{ padding: 14, color: '#536675', fontSize: 13 }}>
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
                  <span className="chat-avatar">
                    {(selectedPeer.name || 'U').charAt(0).toUpperCase()}
                  </span>
                  <div>
                    <strong style={{ display: 'block', fontSize: 15 }}>
                      {selectedPeer.name}
                    </strong>
                    <small style={{ color: '#536675', fontSize: 12 }}>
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
                        Type <code>/</code> to tag and share any uploaded resource.
                      </p>
                    </div>
                  </div>
                )}
                <div ref={bottomRef} />
              </div>

              <div className="chat-composer">
                <ResourceSlashInput
                  value={draft}
                  onChange={setDraft}
                  taggedResources={taggedResources}
                  onTagResource={(res) => setTaggedResources((prev) => [...prev, res])}
                  onUntagResource={(id) =>
                    setTaggedResources((prev) => prev.filter((r) => r.id !== id))
                  }
                  onSubmit={handleSend}
                  placeholder="Write a message or type / to tag a resource..."
                  disabled={sending}
                />

                <button
                  type="button"
                  className="dc-btn-primary"
                  onClick={handleSend}
                  disabled={sending || (!draft.trim() && taggedResources.length === 0)}
                >
                  {sending ? 'Sending...' : 'Send'}
                </button>
              </div>
            </>
          ) : (
            <div className="chat-empty-state">
              <div>
                <strong>Select a user to start chatting</strong>
                <p style={{ marginTop: 6, fontSize: 13 }}>
                  Supports disappearing messages and <code>/</code> resource tagging.
                </p>
              </div>
            </div>
          )}
        </div>
      </section>
    </main>
  );
}
