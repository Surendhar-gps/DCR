import { useState } from 'react';
import { X, ArrowUp } from 'lucide-react';
import { askRecileAi } from '../services/api';
import { useResources } from '../context/ResourceContext';
import ResourceSlashInput from './ResourceSlashInput';
import TaggedResourcePills from './TaggedResourcePills';
import AiMarkdown from './AiMarkdown';
import { openResourcePreview } from '../utils/openResource';
import { BotIcon } from './icons';
import '../styles/NewModules.css';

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
      text: 'Type /resource-name and press Enter to open a resource right away, or ask any question.',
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
        text: `Opening "${resource.title}"...`,
        taggedResources: [resource],
      },
    ]);
    try {
      await openResourcePreview(resource.id);
    } catch (err) {
      setItems((prev) => [
        ...prev,
        { id: `e-${Date.now()}`, role: 'assistant', text: err.message || 'Could not open resource.' },
      ]);
    }
  }

  async function handleSend() {
    const trimmed = input.trim();
    if (!trimmed && tagged.length === 0) return;

    // If the user typed "/resource-name" directly and pressed Enter without using autocomplete
    if (trimmed.startsWith('/') && tagged.length === 0 && !trimmed.slice(1).includes(' ')) {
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
    setInput('');
    setTagged([]);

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
      setItems((prev) => [
        ...prev,
        {
          id: `a-${Date.now()}`,
          role: 'assistant',
          text: res?.answer || 'No response received.',
          taggedResources: res?.attachedResources || [],
        },
      ]);
    } catch (err) {
      setItems((prev) => [
        ...prev,
        { id: `e-${Date.now()}`, role: 'assistant', text: err.message || 'Unable to reply right now.' },
      ]);
    } finally {
      setBusy(false);
    }
  }

  return (
    <>
      {open && (
        <section className="chatbot-drawer" aria-label="Quick Chatbot">
          <header className="chatbot-head">
            <div>
              <strong>Spark AI Bot</strong>
              <small>Type / to list & open resources</small>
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
                  <AiMarkdown content={item.text} />
                ) : (
                  <div>{item.text}</div>
                )}
                {item.taggedResources?.length > 0 && (
                  <TaggedResourcePills resources={item.taggedResources} />
                )}
              </div>
            ))}
            {busy && <div className="chatbot-msg assistant">Thinking...</div>}
          </div>

          <div className="chatbot-foot">
            <ResourceSlashInput
              value={input}
              onChange={setInput}
              taggedResources={tagged}
              onTagResource={(res) => setTagged((prev) => [...prev, res])}
              onUntagResource={(id) => setTagged((prev) => prev.filter((r) => r.id !== id))}
              onDirectResourceEnter={openDirectResource}
              onSubmit={handleSend}
              placeholder="/resource to open, or ask..."
              disabled={busy}
              ariaLabel="Chatbot input"
            />
            <button
              type="button"
              className="dc-btn-primary"
              style={{ padding: '10px 12px', minHeight: 42 }}
              onClick={handleSend}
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
