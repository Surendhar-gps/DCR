import { useEffect, useRef, useState } from 'react';
import { ArrowUp, Check, Copy, Plus, RotateCcw, Square } from 'lucide-react';
import { streamSparkAi } from '../services/api';
import { useToast } from '../context/ToastContext';
import ResourceSlashInput from '../components/ResourceSlashInput';
import TaggedResourcePills from '../components/TaggedResourcePills';
import AiMarkdown from '../components/AiMarkdown';
import '../styles/NewModules.css';

const SESSION_KEY = 'doffice_spark_ai_session_v1';

const STARTER_PROMPTS = [
  {
    title: 'Solve & translate from a PDF',
    hint: 'Attach a resource with / and ask for code in Python, step-by-step explanations, or solutions.',
    prompt: 'Give me the Python code and explanation for the first question in this resource.',
  },
  {
    title: 'Generate practice questions',
    hint: 'Create exam-style questions and model answers from your notes.',
    prompt: 'Create 5 practice questions with clear answers based on these topics.',
  },
  {
    title: 'Explain a concept line by line',
    hint: 'Break down complex algorithms, theories, or formulas with examples.',
    prompt: 'Explain the key concepts simply step by step with concrete examples.',
  },
  {
    title: 'Build a structured revision sheet',
    hint: 'Turn notes or slides into organized bullet points and comparison tables.',
    prompt: 'Make a clean revision summary with headings, key points, and a quick reference table.',
  },
];

function loadSessionMessages() {
  try {
    const raw = sessionStorage.getItem(SESSION_KEY);
    if (!raw) return [];
    const parsed = JSON.parse(raw);
    return Array.isArray(parsed) ? parsed : [];
  } catch {
    return [];
  }
}

export default function SparkAiPage() {
  const toast = useToast();
  const [messages, setMessages] = useState(loadSessionMessages);
  const [prompt, setPrompt] = useState('');
  const [attachedResources, setAttachedResources] = useState([]);
  const [streaming, setStreaming] = useState(false);
  const [errorState, setErrorState] = useState(null); // { message, retryPayload }
  const [copiedId, setCopiedId] = useState(null);

  const streamRef = useRef(null);
  const pinnedToBottomRef = useRef(true);
  const abortControllerRef = useRef(null);

  useEffect(() => {
    try {
      const finishedOnly = messages.filter((m) => !m.streaming);
      sessionStorage.setItem(SESSION_KEY, JSON.stringify(finishedOnly));
    } catch {
      // Ignore storage quota errors.
    }
  }, [messages]);

  useEffect(() => {
    if (pinnedToBottomRef.current && streamRef.current) {
      streamRef.current.scrollTop = streamRef.current.scrollHeight;
    }
  }, [messages, streaming]);

  useEffect(() => {
    return () => {
      abortControllerRef.current?.abort();
    };
  }, []);

  function handleStreamScroll() {
    const el = streamRef.current;
    if (!el) return;
    const distanceFromBottom = el.scrollHeight - el.scrollTop - el.clientHeight;
    pinnedToBottomRef.current = distanceFromBottom < 72;
  }

  function buildHistoryPayload(msgList) {
    return msgList
      .filter((m) => !m.streaming && m.text && m.text.trim())
      .map((m) => ({
        role: m.role === 'assistant' ? 'assistant' : 'user',
        text: m.text.trim(),
      }));
  }

  function collectAllSessionResourceIds(msgList, latestAttached) {
    const ids = [];
    for (const r of latestAttached || []) {
      if (r?.id && !ids.includes(r.id)) ids.push(r.id);
    }
    for (let i = msgList.length - 1; i >= 0 && ids.length < 3; i -= 1) {
      for (const r of msgList[i].attachedResources || []) {
        if (r?.id && !ids.includes(r.id) && ids.length < 3) {
          ids.push(r.id);
        }
      }
    }
    return ids;
  }

  async function runStreamRequest({
    cleanPrompt,
    currentAttached,
    baseMessages,
    preserveUserInput = false,
  }) {
    abortControllerRef.current?.abort();
    const controller = new AbortController();
    abortControllerRef.current = controller;

    const userMsgId = `u-${Date.now()}`;
    const assistantMsgId = `a-${Date.now() + 1}`;
    const history = buildHistoryPayload(baseMessages);
    const resourceIds = collectAllSessionResourceIds(baseMessages, currentAttached);

    const userMsg = {
      id: userMsgId,
      role: 'user',
      text: cleanPrompt,
      attachedResources: currentAttached,
    };

    const assistantPlaceholder = {
      id: assistantMsgId,
      role: 'assistant',
      text: '',
      attachedResources: [],
      streaming: true,
    };

    pinnedToBottomRef.current = true;
    setMessages([...baseMessages, userMsg, assistantPlaceholder]);
    if (!preserveUserInput) {
      setPrompt('');
      setAttachedResources([]);
    }
    setErrorState(null);
    setStreaming(true);

    let failed = false;

    try {
      await streamSparkAi({
        prompt: cleanPrompt,
        resourceIds,
        history,
        signal: controller.signal,
        onToken(token) {
          setMessages((prev) =>
            prev.map((m) =>
              m.id === assistantMsgId ? { ...m, text: `${m.text}${token}` } : m
            )
          );
        },
        onDone(evt) {
          setMessages((prev) =>
            prev.map((m) =>
              m.id === assistantMsgId
                ? {
                    ...m,
                    streaming: false,
                    attachedResources: Array.isArray(evt?.attachedResources)
                      ? evt.attachedResources
                      : m.attachedResources,
                  }
                : m
            )
          );
        },
        onError(message, retryable) {
          failed = true;
          setMessages((prev) =>
            prev.filter((m) => !(m.id === assistantMsgId && !m.text.trim()))
          );
          setMessages((prev) =>
            prev.map((m) => (m.id === assistantMsgId ? { ...m, streaming: false } : m))
          );
          setErrorState({
            message,
            retryable,
            retryPayload: { cleanPrompt, currentAttached, baseMessages },
          });
        },
      });
    } catch (err) {
      failed = true;
      setMessages((prev) =>
        prev.filter((m) => !(m.id === assistantMsgId && !m.text.trim()))
      );
      setMessages((prev) =>
        prev.map((m) => (m.id === assistantMsgId ? { ...m, streaming: false } : m))
      );
      setErrorState({
        message: err?.message || 'Unable to reach Spark AI right now. Please try again.',
        retryable: true,
        retryPayload: { cleanPrompt, currentAttached, baseMessages },
      });
    } finally {
      if (abortControllerRef.current === controller) {
        abortControllerRef.current = null;
      }
      setStreaming(false);
      if (!failed && controller.signal.aborted) {
        setMessages((prev) =>
          prev
            .filter((m) => !(m.id === assistantMsgId && !m.text.trim()))
            .map((m) => (m.id === assistantMsgId ? { ...m, streaming: false } : m))
        );
      }
    }
  }

  async function submitPrompt(textOverride) {
    if (streaming) return;
    const rawText = (textOverride ?? prompt).trim();
    const currentAttached = [...attachedResources];
    const cleanPrompt =
      rawText ||
      (currentAttached.length > 0
        ? `Summarize and explain ${currentAttached.map((r) => r.title).join(', ')}.`
        : '');

    if (!cleanPrompt) return;

    await runStreamRequest({
      cleanPrompt,
      currentAttached,
      baseMessages: messages.filter((m) => !m.streaming),
      preserveUserInput: Boolean(textOverride),
    });
  }

  function handleStop() {
    abortControllerRef.current?.abort();
  }

  async function handleRegenerate(assistantIdx) {
    if (streaming) return;
    const precedingUserIdx = (() => {
      for (let i = assistantIdx - 1; i >= 0; i -= 1) {
        if (messages[i].role === 'user') return i;
      }
      return -1;
    })();
    if (precedingUserIdx === -1) return;

    const targetUserMsg = messages[precedingUserIdx];
    const baseMessages = messages.slice(0, precedingUserIdx).filter((m) => !m.streaming);
    await runStreamRequest({
      cleanPrompt: targetUserMsg.text,
      currentAttached: targetUserMsg.attachedResources || [],
      baseMessages,
      preserveUserInput: true,
    });
  }

  async function handleRetry() {
    if (!errorState?.retryPayload || streaming) return;
    const { cleanPrompt, currentAttached, baseMessages } = errorState.retryPayload;
    await runStreamRequest({
      cleanPrompt,
      currentAttached,
      baseMessages,
      preserveUserInput: true,
    });
  }

  async function handleCopyAnswer(msg) {
    try {
      await navigator.clipboard.writeText(msg.text || '');
      setCopiedId(msg.id);
      toast.success('Response copied to clipboard.');
      window.setTimeout(() => {
        setCopiedId((cur) => (cur === msg.id ? null : cur));
      }, 1800);
    } catch {
      toast.error('Could not copy to clipboard.');
    }
  }

  function handleNewChat() {
    abortControllerRef.current?.abort();
    setMessages([]);
    setAttachedResources([]);
    setPrompt('');
    setErrorState(null);
    setStreaming(false);
    try {
      sessionStorage.removeItem(SESSION_KEY);
    } catch {
      // Ignore storage error.
    }
  }

  const canSend = !streaming && (prompt.trim().length > 0 || attachedResources.length > 0);

  return (
    <main className="ai-page-shell">
      <div className="ai-topbar">
        <div className="ai-brand-pill">
          <span aria-hidden="true">✦</span>
          <span>Spark AI</span>
        </div>

        <button
          type="button"
          className="dc-btn-secondary"
          onClick={handleNewChat}
          disabled={messages.length === 0 && !prompt.trim() && attachedResources.length === 0}
        >
          <Plus size={16} />
          <span>New chat</span>
        </button>
      </div>

      {errorState && (
        <div className="ai-retry-banner" role="alert">
          <span>{errorState.message}</span>
          {errorState.retryable && (
            <button
              type="button"
              className="dc-btn-secondary"
              onClick={handleRetry}
              disabled={streaming}
            >
              <RotateCcw size={14} />
              <span>Retry</span>
            </button>
          )}
        </div>
      )}

      <section className="ai-canvas">
        <div className="ai-stream" ref={streamRef} onScroll={handleStreamScroll}>
          {messages.length === 0 ? (
            <div className="ai-welcome">
              <h1>What can Spark AI help you with?</h1>
              <p>
                Type <code>/</code> in the prompt bar below to attach any uploaded PDF, slides, or notes, then ask for code, explanations, summaries, or practice questions.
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
              {messages.map((m, idx) => (
                <div key={m.id} className={`ai-row ${m.role}`}>
                  {m.role === 'assistant' && (
                    <div className="ai-avatar" aria-hidden="true">✦</div>
                  )}

                  <div className="ai-msg-col">
                    <div className="ai-msg-card">
                      {m.role === 'user' ? (
                        <div className="ai-user-text">{m.text}</div>
                      ) : m.streaming && !m.text ? (
                        <div className="ai-typing-dots" aria-label="Spark AI is typing">
                          <span />
                          <span />
                          <span />
                        </div>
                      ) : (
                        <AiMarkdown content={m.text} />
                      )}

                      {m.attachedResources?.length > 0 && (
                        <TaggedResourcePills resources={m.attachedResources} />
                      )}
                    </div>

                    {m.role === 'assistant' && !m.streaming && m.text && (
                      <div className="ai-msg-actions">
                        <button
                          type="button"
                          className="ai-msg-action-btn"
                          onClick={() => handleCopyAnswer(m)}
                          title="Copy answer"
                        >
                          {copiedId === m.id ? <Check size={14} /> : <Copy size={14} />}
                          <span>{copiedId === m.id ? 'Copied' : 'Copy'}</span>
                        </button>
                        <button
                          type="button"
                          className="ai-msg-action-btn"
                          onClick={() => handleRegenerate(idx)}
                          disabled={streaming}
                          title="Regenerate response"
                        >
                          <RotateCcw size={14} />
                          <span>Regenerate</span>
                        </button>
                      </div>
                    )}
                  </div>
                </div>
              ))}
            </div>
          )}
        </div>

        <div className="ai-composer-dock">
          <div className="ai-composer-pill">
            <ResourceSlashInput
              multiline
              autoGrow
              enterToSubmit
              value={prompt}
              onChange={setPrompt}
              taggedResources={attachedResources}
              onTagResource={(res) => setAttachedResources((prev) => [...prev, res])}
              onUntagResource={(id) =>
                setAttachedResources((prev) => prev.filter((r) => r.id !== id))
              }
              onSubmit={() => submitPrompt()}
              placeholder="Ask Spark AI anything, or type / to attach a resource..."
              disabled={streaming}
              ariaLabel="Ask Spark AI"
            />

            {streaming ? (
              <button
                type="button"
                className="ai-send-btn is-stop"
                onClick={handleStop}
                aria-label="Stop generating"
                title="Stop generating"
              >
                <Square size={15} fill="currentColor" />
              </button>
            ) : (
              <button
                type="button"
                className="ai-send-btn"
                onClick={() => submitPrompt()}
                disabled={!canSend}
                aria-label="Send message to Spark AI"
                title="Send"
              >
                <ArrowUp size={19} strokeWidth={2.4} />
              </button>
            )}
          </div>
          <p className="ai-footnote">
            Type <code>/</code> to attach a resource · Enter to send · Shift+Enter for new line
          </p>
        </div>
      </section>
    </main>
  );
}
