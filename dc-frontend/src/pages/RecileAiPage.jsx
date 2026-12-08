import { useRef, useState } from 'react';
import { askRecileAi } from '../services/api';
import ResourceSlashInput from '../components/ResourceSlashInput';
import TaggedResourcePills from '../components/TaggedResourcePills';
import '../styles/NewModules.css';

export default function RecileAiPage() {
  const [messages, setMessages] = useState([
    {
      id: 'welcome',
      role: 'assistant',
      text: 'Hi! I am Recile AI. Type / to attach any uploaded resource, then ask questions about it or any study topic.',
      attachedResources: [],
    },
  ]);
  const [prompt, setPrompt] = useState('');
  const [attachedResources, setAttachedResources] = useState([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');
  const bottomRef = useRef(null);

  async function handleAsk() {
    const clean = prompt.trim();
    if (!clean || loading) return;

    const currentAttached = [...attachedResources];
    const userMsg = {
      id: `u-${Date.now()}`,
      role: 'user',
      text: clean,
      attachedResources: currentAttached,
    };

    setMessages((prev) => [...prev, userMsg]);
    setPrompt('');
    setError('');

    try {
      setLoading(true);
      const res = await askRecileAi({
        prompt: clean,
        resourceIds: currentAttached.map((r) => r.id),
      });

      setMessages((prev) => [
        ...prev,
        {
          id: `a-${Date.now()}`,
          role: 'assistant',
          text: res?.answer || 'No response received.',
          attachedResources: res?.attachedResources || [],
        },
      ]);
      setAttachedResources([]);
      window.setTimeout(() => bottomRef.current?.scrollIntoView({ behavior: 'smooth' }), 60);
    } catch (err) {
      setError(err.message || 'Unable to query Recile AI.');
    } finally {
      setLoading(false);
    }
  }

  return (
    <main className="dc-page">
      <div className="dc-page-head">
        <div>
          <span className="dc-eyebrow">SMART STUDY ASSISTANT</span>
          <h1>Recile AI</h1>
          <p>Type <code>/</code> and choose a resource to attach it, then ask questions.</p>
        </div>
      </div>

      {error && <div className="dc-error" style={{ marginBottom: 14 }}>{error}</div>}

      <section className="dc-card ai-panel">
        <div className="ai-messages">
          {messages.map((m) => (
            <div key={m.id} className={`ai-msg ${m.role}`}>
              <div>{m.text}</div>
              {m.attachedResources?.length > 0 && (
                <TaggedResourcePills resources={m.attachedResources} />
              )}
            </div>
          ))}
          {loading && (
            <div className="ai-msg assistant">Thinking...</div>
          )}
          <div ref={bottomRef} />
        </div>

        <div className="ai-composer">
          <ResourceSlashInput
            value={prompt}
            onChange={setPrompt}
            taggedResources={attachedResources}
            onTagResource={(res) => setAttachedResources((prev) => [...prev, res])}
            onUntagResource={(id) =>
              setAttachedResources((prev) => prev.filter((r) => r.id !== id))
            }
            onSubmit={handleAsk}
            placeholder="Type / to attach a resource, then ask your question..."
            disabled={loading}
            ariaLabel="Ask Recile AI"
          />

          <button
            type="button"
            className="dc-btn-primary"
            onClick={handleAsk}
            disabled={loading || !prompt.trim()}
          >
            {loading ? 'Asking...' : 'Ask AI'}
          </button>
        </div>
      </section>
    </main>
  );
}
