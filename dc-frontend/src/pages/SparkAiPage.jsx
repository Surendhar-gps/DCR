import { useEffect, useRef, useState } from 'react';
import { ArrowUp } from 'lucide-react';
import { askRecileAi } from '../services/api';
import ResourceSlashInput from '../components/ResourceSlashInput';
import TaggedResourcePills from '../components/TaggedResourcePills';
import '../styles/NewModules.css';

const STARTER_PROMPTS = [
  {
    title: 'Summarize a study resource',
    hint: 'Type / to list and attach any uploaded PDF, PPT, or DOC.',
    prompt: 'Summarize the main concepts and key points from this resource.',
  },
  {
    title: 'Generate practice questions',
    hint: 'Create quick exam-style questions and answers from your notes.',
    prompt: 'Create 5 practice questions with brief answers to test my understanding.',
  },
  {
    title: 'Explain a tough topic simply',
    hint: 'Break down complex algorithms, theories, or formulas step by step.',
    prompt: 'Explain the key concepts simply with clear examples.',
  },
  {
    title: 'Build a quick revision sheet',
    hint: 'Turn notes or slides into crisp bullet points for fast review.',
    prompt: 'Make a concise bullet-point revision sheet.',
  },
];

export default function SparkAiPage() {
  const [messages, setMessages] = useState([]);
  const [prompt, setPrompt] = useState('');
  const [attachedResources, setAttachedResources] = useState([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');
  const streamRef = useRef(null);

  useEffect(() => {
    if (streamRef.current) {
      streamRef.current.scrollTop = streamRef.current.scrollHeight;
    }
  }, [messages.length, loading]);

  async function submitPrompt(textOverride) {
    const clean = (textOverride ?? prompt).trim();
    if (!clean || loading) return;

    const currentAttached = [...attachedResources];
    const userMsg = {
      id: `u-${Date.now()}`,
      role: 'user',
      text: clean,
      attachedResources: currentAttached,
    };

    setMessages((prev) => [...prev, userMsg]);
    if (!textOverride) setPrompt('');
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
    } catch (err) {
      setError(err.message || 'Unable to query Spark AI.');
    } finally {
      setLoading(false);
    }
  }

  return (
    <main className="ai-page-shell">
      <div className="ai-topbar">
        <div className="ai-brand-pill">
          <span aria-hidden="true">✦</span>
          <span>Spark AI</span>
        </div>

        {messages.length > 0 && (
          <button
            type="button"
            className="dc-btn-secondary"
            onClick={() => {
              setMessages([]);
              setAttachedResources([]);
              setError('');
            }}
          >
            New Chat
          </button>
        )}
      </div>

      {error && (
        <div className="dc-error" style={{ marginBottom: 12 }}>
          {error}
        </div>
      )}

      <section className="ai-canvas">
        <div className="ai-stream" ref={streamRef}>
          {messages.length === 0 ? (
            <div className="ai-welcome">
              <h1>What can Spark AI help you with?</h1>
              <p>
                Type <code>/</code> in the prompt bar below to list and attach any uploaded resource, then ask questions about it.
              </p>

              <div className="ai-starter-grid">
                {STARTER_PROMPTS.map((card) => (
                  <button
                    key={card.title}
                    type="button"
                    className="ai-starter-card"
                    onClick={() => setPrompt(card.prompt)}
                  >
                    <strong>{card.title}</strong>
                    <span>{card.hint}</span>
                  </button>
                ))}
              </div>
            </div>
          ) : (
            <div className="ai-stream-inner">
              {messages.map((m) => (
                <div key={m.id} className={`ai-row ${m.role}`}>
                  {m.role === 'assistant' && (
                    <div className="ai-avatar" aria-hidden="true">✦</div>
                  )}
                  <div className="ai-msg-card">
                    <div>{m.text}</div>
                    {m.attachedResources?.length > 0 && (
                      <TaggedResourcePills resources={m.attachedResources} />
                    )}
                  </div>
                </div>
              ))}

              {loading && (
                <div className="ai-row assistant">
                  <div className="ai-avatar" aria-hidden="true">✦</div>
                  <div className="ai-msg-card">Thinking...</div>
                </div>
              )}
            </div>
          )}
        </div>

        <div className="ai-composer-dock">
          <div className="ai-composer-pill">
            <ResourceSlashInput
              value={prompt}
              onChange={setPrompt}
              taggedResources={attachedResources}
              onTagResource={(res) => setAttachedResources((prev) => [...prev, res])}
              onUntagResource={(id) =>
                setAttachedResources((prev) => prev.filter((r) => r.id !== id))
              }
              onSubmit={() => submitPrompt()}
              placeholder="Message Spark AI (type / to list & attach a resource)..."
              disabled={loading}
              ariaLabel="Ask Spark AI"
            />

            <button
              type="button"
              className="ai-send-btn"
              onClick={() => submitPrompt()}
              disabled={loading || !prompt.trim()}
              aria-label="Send message to Spark AI"
              title="Send"
            >
              <ArrowUp size={19} strokeWidth={2.4} />
            </button>
          </div>
          <p className="ai-footnote">
            Type <code>/</code> to list resources · Press Enter to send
          </p>
        </div>
      </section>
    </main>
  );
}
