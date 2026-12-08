import { useState } from 'react';
import { X, ArrowUp } from 'lucide-react';
import { askRecileAi } from '../services/api';
import { useResources } from '../context/ResourceContext';
import ResourceSlashInput from './ResourceSlashInput';
import TaggedResourcePills from './TaggedResourcePills';
import AiMarkdown from './AiMarkdown';
import { AiActionResultCard, AiPendingActionCard } from './AiActionCards';
import { openResourcePreview } from '../utils/openResource';
import { BotIcon } from './icons';
import { emitDataUpdate } from '../hooks/useAutoRefresh';
import '../styles/NewModules.css';

const QUICK_CHIPS = [
  { label: 'Set a reminder', prompt: 'Remind me to review notes tomorrow at 6 pm' },
  { label: 'Create a group', prompt: 'Create a group called Study Squad' },
  { label: 'Assign a task', prompt: 'Show my groups to assign a task' },
];

export default function ChatbotWidget() {
  const { resources } = useResources();
  const [open, setOpen] = useState(false);
  const [input, setInput] = useState('');
  const [tagged, setTagged] = useState([]);
  const [busy, setBusy] = useState(false);
  const [items, setItems] = useState([
    {
      id: 'init',
      role: 'assistant',
      text: 'Hi! I am **Spark AI**. Ask questions, type `/resource` to open files, or request actions like reminders, groups, and assignments.',
      taggedResources: [],
    },
  ]);

  async function openDirectResource(resource) {
    setItems((prev) => [
      ...prev,
      { id: `u-${Date.now()}`, role: 'user', text: `/${resource.title}`, taggedResources: [] },
      {
        id: `a-${Date.now()}`,
        role: 'assistant',
        text: `Opening **${resource.title}**...`,
        taggedResources: [resource],
      },
    ]);
    try {
      await openResourcePreview(resource.id);
    } catch (err) {
      if (res?.actionResult) {
        emitDataUpdate(['groups', 'reminders', 'resources', 'notifications']);
      }
      setItems((prev) => [
        ...prev,
        { id: `e-${Date.now()}`, role: 'assistant', text: err.message || 'Could not open resource.' },
      ]);
    }
  }

  async function handleSend(textOverride = null) {
    const trimmed = (textOverride ?? input).trim();
    if (!trimmed && tagged.length === 0) return;

    if (!textOverride && trimmed.startsWith('/') && tagged.length === 0 && !trimmed.slice(1).includes(' ')) {
      const q = trimmed.slice(1).trim().toLowerCase();
      const match =
        resources.find((r) => (r.title || '').toLowerCase() === q) ||
        resources.find((r) => (r.title || '').toLowerCase().includes(q));
      if (match) {
        setInput('');
        await openDirectResource(match);
        return;
      }
    }

    const question = trimmed || `Summarize ${tagged.map((r) => r.title).join(', ')}`;
    const attached = [...tagged];

    setItems((prev) => [
      ...prev,
      { id: `u-${Date.now()}`, role: 'user', text: question, taggedResources: attached },
    ]);
    if (!textOverride) {
      setInput('');
      setTagged([]);
    }

    try {
      setBusy(true);
      const history = items
        .filter((m) => m.id !== 'init' && m.text)
        .slice(-12)
        .map((m) => ({ role: m.role, text: m.text }));
      const res = await askRecileAi({
        prompt: question,
        resourceIds: attached.map((r) => r.id),
        history,
      });
      if (res?.actionResult) {
        emitDataUpdate(['groups', 'reminders', 'resources', 'notifications']);
      }
      setItems((prev) => [
        ...prev,
        {
          id: `a-${Date.now()}`,
          role: 'assistant',
          text: res?.answer || 'No response received.',
          taggedResources: res?.attachedResources || [],
          pendingAction: res?.pendingAction || null,
          actionResult: res?.actionResult || null,
        },
      ]);
    } catch (err) {
      if (res?.actionResult) {
        emitDataUpdate(['groups', 'reminders', 'resources', 'notifications']);
      }
      setItems((prev) => [
        ...prev,
        { id: `e-${Date.now()}`, role: 'assistant', text: err.message || 'Unable to reply right now.' },
      ]);
    } finally {
      setBusy(false);
    }
  }

  function handleActionConfirmed(msgId, result) {
    setItems((prev) =>
      prev.map((m) => (m.id === msgId ? { ...m, pendingAction: null, actionResult: result } : m))
    );
    emitDataUpdate(['groups', 'reminders', 'resources', 'notifications']);
  }

  function handleActionCancelled(msgId) {
    setItems((prev) =>
      prev.map((m) =>
        m.id === msgId ? { ...m, pendingAction: null, text: `${m.text}\n\n_Action cancelled._` } : m
      )
    );
  }

  function handleActionUndone(msgId) {
    setItems((prev) =>
      prev.map((m) =>
        m.id === msgId && m.actionResult ? { ...m, actionResult: { ...m.actionResult, undone: true } } : m
      )
    );
    emitDataUpdate(['reminders', 'notifications']);
  }

  return (
    <>
      {open && (
        <section className="chatbot-drawer" aria-label="Quick Chatbot">
          <header className="chatbot-head">
            <div>
              <strong>Spark AI Assistant</strong>
              <small>Ask questions, attach files, or run actions</small>
            </div>
            <button
              type="button"
              className="dc-icon-close"
              onClick={() => setOpen(false)}
              aria-label="Close chatbot"
            >
              <X size={17} strokeWidth={2.2} />
            </button>
          </header>

          <div className="chatbot-body">
            {items.map((item) => (
              <div key={item.id} className={`chatbot-msg ${item.role}`}>
                {item.role === 'assistant' ? (
                  <>
                    <AiMarkdown
                      content={item.text}
                      sources={item.taggedResources || []}
                      onOpenSource={(src) => openResourcePreview(src.id, src.page)}
                    />
                    {item.pendingAction && (
                      <AiPendingActionCard
                        pending={item.pendingAction}
                        onConfirmed={(res) => handleActionConfirmed(item.id, res)}
                        onCancelled={() => handleActionCancelled(item.id)}
                      />
                    )}
                    {item.actionResult && (
                      <AiActionResultCard
                        result={item.actionResult}
                        onUndone={() => handleActionUndone(item.id)}
                      />
                    )}
                  </>
                ) : (
                  <div>{item.text}</div>
                )}
                {item.taggedResources?.length > 0 && (
                  <TaggedResourcePills resources={item.taggedResources} />
                )}
              </div>
            ))}

            {items.length === 1 && !busy && (
              <div className="ai-quick-actions-row">
                {QUICK_CHIPS.map((c) => (
                  <button
                    key={c.label}
                    type="button"
                    className="ai-suggestion-chip"
                    onClick={() => handleSend(c.prompt)}
                  >
                    {c.label}
                  </button>
                ))}
              </div>
            )}

            {busy && <div className="chatbot-msg assistant">Thinking...</div>}
          </div>

          <div className="chatbot-foot">
            <ResourceSlashInput
              allowFileUpload
              value={input}
              onChange={setInput}
              taggedResources={tagged}
              onTagResource={(res) => setTagged((prev) => [...prev, res])}
              onUntagResource={(id) => setTagged((prev) => prev.filter((r) => r.id !== id))}
              onDirectResourceEnter={openDirectResource}
              onSubmit={() => handleSend()}
              placeholder="/resource, attach file, or action..."
              disabled={busy}
              ariaLabel="Chatbot input"
            />
            <button
              type="button"
              className="dc-btn-primary"
              style={{ padding: '10px 12px', minHeight: 42 }}
              onClick={() => handleSend()}
              disabled={busy || (!input.trim() && tagged.length === 0)}
              aria-label="Send"
            >
              <ArrowUp size={18} strokeWidth={2.3} />
            </button>
          </div>
        </section>
      )}

      <button
        type="button"
        className="chatbot-fab"
        onClick={() => setOpen((v) => !v)}
        aria-label="Toggle Spark AI Chatbot"
        title="Spark AI Quick Resource Opener & Assistant"
      >
        <BotIcon />
      </button>
    </>
  );
}
