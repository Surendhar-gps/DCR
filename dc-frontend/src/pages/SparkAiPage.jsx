import { useEffect, useRef, useState } from 'react';
import {
  ArrowUp,
  Check,
  ChevronLeft,
  ChevronRight,
  Copy,
  FileText,
  Pencil,
  Plus,
  RefreshCw,
  RotateCcw,
  Square,
} from 'lucide-react';
import { streamSparkAi } from '../services/api';
import { useToast } from '../context/ToastContext';
import { openResourcePreview } from '../utils/openResource';
import ResourceSlashInput from '../components/ResourceSlashInput';
import TaggedResourcePills from '../components/TaggedResourcePills';
import AiMarkdown from '../components/AiMarkdown';
import '../styles/NewModules.css';

const SESSION_KEY = 'doffice_spark_ai_session_v1';

const STARTER_PROMPTS = [
  {
    title: 'Solve & translate from a PDF',
    hint: 'Attach a resource with / and ask for Python code, step-by-step explanations, or solutions.',
    prompt: 'Give me the Python code and explanation for the first question in this resource.',
  },
  {
    title: 'Generate practice questions',
    hint: 'Create exam-style questions and clear answers from your notes.',
    prompt: 'Create 5 practice questions with clear answers based on these topics.',
  },
  {
    title: 'Explain a concept simply',
    hint: 'Break down complex algorithms, theories, or formulas step by step.',
    prompt: 'Explain the key concepts simply with concrete examples.',
  },
  {
    title: 'Build a structured revision sheet',
    hint: 'Turn notes or slides into short headings, bullets, and comparison tables.',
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

function defaultSuggestions(hasSources) {
  return hasSources
    ? ['Explain simpler', 'Give an example', 'Make a quiz']
    : ['Explain simpler', 'Give an example', 'Summarize key points'];
}

export default function SparkAiPage() {
  const toast = useToast();
  const [messages, setMessages] = useState(loadSessionMessages);
  const [prompt, setPrompt] = useState('');
  const [attachedResources, setAttachedResources] = useState([]);
  const [streaming, setStreaming] = useState(false);
  const [errorState, setErrorState] = useState(null);
  const [copiedId, setCopiedId] = useState(null);

  // User message editing state
  const [editingMsgId, setEditingMsgId] = useState(null);
  const [editText, setEditText] = useState('');
  const [editAttached, setEditAttached] = useState([]);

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

  async function openSourcePreview(source) {
    try {
      await openResourcePreview(source.id, source.page);
    } catch (err) {
      toast.error(err?.message || 'Unable to open source preview.');
    }
  }

  async function runStreamRequest({
    cleanPrompt,
    currentAttached,
    baseMessages,
    preserveComposer = false,
    existingVersions = null,
    activeVersionIndex = 0,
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
      ...(existingVersions ? { versions: existingVersions, activeVersion: activeVersionIndex } : {}),
    };

    const assistantPlaceholder = {
      id: assistantMsgId,
      role: 'assistant',
      text: '',
      attachedResources: [],
      suggestions: [],
      streaming: true,
    };

    pinnedToBottomRef.current = true;
    setMessages([...baseMessages, userMsg, assistantPlaceholder]);
    if (!preserveComposer) {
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
                    suggestions: Array.isArray(evt?.suggestions) ? evt.suggestions : [],
                  }
                : m
            )
          );
        },
        onError(message, retryable) {
          failed = true;
          setMessages((prev) =>
            prev
              .filter((m) => !(m.id === assistantMsgId && !m.text.trim()))
              .map((m) => (m.id === assistantMsgId ? { ...m, streaming: false } : m))
          );
          setErrorState({
            message,
            retryable,
            retryPayload: {
              cleanPrompt,
              currentAttached,
              baseMessages,
              existingVersions,
              activeVersionIndex,
            },
          });
        },
      });
    } catch (err) {
      failed = true;
      setMessages((prev) =>
        prev
          .filter((m) => !(m.id === assistantMsgId && !m.text.trim()))
          .map((m) => (m.id === assistantMsgId ? { ...m, streaming: false } : m))
      );
      setErrorState({
        message: err?.message || 'Unable to reach Spark AI right now. Please try again.',
        retryable: true,
        retryPayload: {
          cleanPrompt,
          currentAttached,
          baseMessages,
          existingVersions,
          activeVersionIndex,
        },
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

    setEditingMsgId(null);
    await runStreamRequest({
      cleanPrompt,
      currentAttached,
      baseMessages: messages.filter((m) => !m.streaming),
      preserveComposer: Boolean(textOverride),
    });
  }

  function handleStop() {
    abortControllerRef.current?.abort();
  }

  function startEditingMessage(msg) {
    if (streaming) return;
    setEditingMsgId(msg.id);
    setEditText(msg.text || '');
    setEditAttached([...(msg.attachedResources || [])]);
  }

  function cancelEditing() {
    setEditingMsgId(null);
    setEditText('');
    setEditAttached([]);
  }

  async function handleSaveAndResend(idx) {
    if (streaming) return;
    const cleanEdited =
      editText.trim() ||
      (editAttached.length > 0
        ? `Summarize and explain ${editAttached.map((r) => r.title).join(', ')}.`
        : '');
    if (!cleanEdited) return;

    const targetMsg = messages[idx];
    const baseMessages = messages.slice(0, idx).filter((m) => !m.streaming);
    const currentTail = messages.slice(idx + 1).filter((m) => !m.streaming);

    // Build / update branch version snapshots on this user message
    const existingVersions = Array.isArray(targetMsg.versions)
      ? [...targetMsg.versions]
      : [
          {
            text: targetMsg.text,
            attachedResources: targetMsg.attachedResources || [],
            tail: currentTail,
          },
        ];

    const currentVerIdx = targetMsg.activeVersion ?? 0;
    if (existingVersions[currentVerIdx]) {
      existingVersions[currentVerIdx] = {
        ...existingVersions[currentVerIdx],
        text: targetMsg.text,
        attachedResources: targetMsg.attachedResources || [],
        tail: currentTail,
      };
    }

    const nextVersionIndex = existingVersions.length;
    existingVersions.push({
      text: cleanEdited,
      attachedResources: [...editAttached],
      tail: [],
    });

    setEditingMsgId(null);
    await runStreamRequest({
      cleanPrompt: cleanEdited,
      currentAttached: [...editAttached],
      baseMessages,
      preserveComposer: true,
      existingVersions,
      activeVersionIndex: nextVersionIndex,
    });
  }

  async function handleResendUserMessage(idx) {
    if (streaming) return;
    const targetMsg = messages[idx];
    if (!targetMsg) return;
    setEditingMsgId(null);
    await runStreamRequest({
      cleanPrompt: targetMsg.text,
      currentAttached: targetMsg.attachedResources || [],
      baseMessages: messages.slice(0, idx).filter((m) => !m.streaming),
      preserveComposer: true,
      existingVersions: targetMsg.versions || null,
      activeVersionIndex: targetMsg.activeVersion ?? 0,
    });
  }

  function handleSwitchVersion(idx, nextIndex) {
    if (streaming) return;
    const targetMsg = messages[idx];
    const versions = targetMsg?.versions;
    if (!versions || nextIndex < 0 || nextIndex >= versions.length) return;

    const currentVerIdx = targetMsg.activeVersion ?? 0;
    const updatedVersions = versions.map((v, i) =>
      i === currentVerIdx
        ? {
            text: targetMsg.text,
            attachedResources: targetMsg.attachedResources || [],
            tail: messages.slice(idx + 1).filter((m) => !m.streaming),
          }
        : v
    );

    const chosen = updatedVersions[nextIndex];
    const switchedUserMsg = {
      ...targetMsg,
      text: chosen.text,
      attachedResources: chosen.attachedResources || [],
      versions: updatedVersions,
      activeVersion: nextIndex,
    };

    setEditingMsgId(null);
    setErrorState(null);
    setMessages([...messages.slice(0, idx), switchedUserMsg, ...(chosen.tail || [])]);
  }

  async function handleRegenerate(assistantIdx) {
    if (streaming) return;
    let precedingUserIdx = -1;
    for (let i = assistantIdx - 1; i >= 0; i -= 1) {
      if (messages[i].role === 'user') {
        precedingUserIdx = i;
        break;
      }
    }
    if (precedingUserIdx === -1) return;

    const targetUserMsg = messages[precedingUserIdx];
    await runStreamRequest({
      cleanPrompt: targetUserMsg.text,
      currentAttached: targetUserMsg.attachedResources || [],
      baseMessages: messages.slice(0, precedingUserIdx).filter((m) => !m.streaming),
      preserveComposer: true,
      existingVersions: targetUserMsg.versions || null,
      activeVersionIndex: targetUserMsg.activeVersion ?? 0,
    });
  }

  async function handleRetry() {
    if (!errorState?.retryPayload || streaming) return;
    const {
      cleanPrompt,
      currentAttached,
      baseMessages,
      existingVersions,
      activeVersionIndex,
    } = errorState.retryPayload;
    await runStreamRequest({
      cleanPrompt,
      currentAttached,
      baseMessages,
      preserveComposer: true,
      existingVersions,
      activeVersionIndex,
    });
  }

  async function handleCopyText(id, text) {
    try {
      await navigator.clipboard.writeText(text || '');
      setCopiedId(id);
      toast.success('Copied to clipboard.');
      window.setTimeout(() => {
        setCopiedId((cur) => (cur === id ? null : cur));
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
    setEditingMsgId(null);
    setErrorState(null);
    setStreaming(false);
    try {
      sessionStorage.removeItem(SESSION_KEY);
    } catch {
      // Ignore storage error.
    }
  }

  const latestAssistantIdx = (() => {
    for (let i = messages.length - 1; i >= 0; i -= 1) {
      if (messages[i].role === 'assistant') return i;
    }
    return -1;
  })();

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
                Type <code>/</code> in the prompt bar below to attach any uploaded PDF, slides, or notes, then ask for code, clear explanations, formulas, or practice quizzes.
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
              {messages.map((m, idx) => {
                const isEditing = m.role === 'user' && editingMsgId === m.id;
                const isLatestAssistant = idx === latestAssistantIdx;
                const sources = m.attachedResources || [];
                const suggestions =
                  m.suggestions && m.suggestions.length > 0
                    ? m.suggestions
                    : defaultSuggestions(sources.length > 0);
                const versionCount = m.versions?.length || 0;
                const activeVer = m.activeVersion ?? 0;

                return (
                  <div key={m.id} className={`ai-row ${m.role}`}>
                    {m.role === 'assistant' && (
                      <div className="ai-avatar" aria-hidden="true">✦</div>
                    )}

                    <div className="ai-msg-col">
                      {isEditing ? (
                        <div className="ai-user-edit-card">
                          <ResourceSlashInput
                            multiline
                            autoGrow
                            value={editText}
                            onChange={setEditText}
                            taggedResources={editAttached}
                            onTagResource={(res) => setEditAttached((prev) => [...prev, res])}
                            onUntagResource={(id) =>
                              setEditAttached((prev) => prev.filter((r) => r.id !== id))
                            }
                            placeholder="Edit your message or type / to attach a resource..."
                            disabled={streaming}
                            ariaLabel="Edit message"
                          />
                          <div className="ai-user-edit-actions">
                            <button
                              type="button"
                              className="dc-btn-secondary"
                              onClick={cancelEditing}
                              disabled={streaming}
                            >
                              Cancel
                            </button>
                            <button
                              type="button"
                              className="dc-btn-primary"
                              onClick={() => handleSaveAndResend(idx)}
                              disabled={streaming || (!editText.trim() && editAttached.length === 0)}
                            >
                              Save & resend
                            </button>
                          </div>
                        </div>
                      ) : (
                        <div className="ai-msg-card">
                          {m.role === 'user' ? (
                            <>
                              <div className="ai-user-text">{m.text}</div>
                              {sources.length > 0 && <TaggedResourcePills resources={sources} />}
                            </>
                          ) : m.streaming && !m.text ? (
                            <div className="ai-typing-dots" aria-label="Spark AI is typing">
                              <span />
                              <span />
                              <span />
                            </div>
                          ) : (
                            <>
                              <AiMarkdown
                                content={m.text}
                                sources={sources}
                                onOpenSource={openSourcePreview}
                              />

                              {!m.streaming && sources.length > 0 && (
                                <div className="ai-sources-row" aria-label="Sources">
                                  <span className="ai-sources-label">Sources</span>
                                  <div className="ai-sources-list">
                                    {sources.map((src, sIdx) => (
                                      <button
                                        key={`${src.id}-${sIdx}`}
                                        type="button"
                                        className="ai-source-chip"
                                        onClick={() => openSourcePreview(src)}
                                        title={`Open ${src.title}${src.page ? ` (page ${src.page})` : ''}`}
                                      >
                                        <span className="ai-source-num">[{sIdx + 1}]</span>
                                        <FileText size={13} aria-hidden="true" />
                                        <span className="ai-source-title">{src.title}</span>
                                        {src.page ? (
                                          <span className="ai-source-page">p. {src.page}</span>
                                        ) : null}
                                      </button>
                                    ))}
                                  </div>
                                </div>
                              )}
                            </>
                          )}
                        </div>
                      )}

                      {m.role === 'user' && !isEditing && (
                        <div className="ai-user-meta-bar">
                          {versionCount > 1 && (
                            <div className="ai-version-nav" aria-label="Message versions">
                              <button
                                type="button"
                                className="ai-version-btn"
                                onClick={() => handleSwitchVersion(idx, activeVer - 1)}
                                disabled={streaming || activeVer <= 0}
                                aria-label="Previous version"
                              >
                                <ChevronLeft size={14} />
                              </button>
                              <span>
                                {activeVer + 1} / {versionCount}
                              </span>
                              <button
                                type="button"
                                className="ai-version-btn"
                                onClick={() => handleSwitchVersion(idx, activeVer + 1)}
                                disabled={streaming || activeVer >= versionCount - 1}
                                aria-label="Next version"
                              >
                                <ChevronRight size={14} />
                              </button>
                            </div>
                          )}

                          <div className="ai-user-actions">
                            <button
                              type="button"
                              className="ai-msg-action-btn"
                              onClick={() => handleCopyText(m.id, m.text)}
                              title="Copy message"
                              aria-label="Copy message"
                            >
                              {copiedId === m.id ? <Check size={14} /> : <Copy size={14} />}
                              <span>{copiedId === m.id ? 'Copied' : 'Copy'}</span>
                            </button>
                            <button
                              type="button"
                              className="ai-msg-action-btn"
                              onClick={() => startEditingMessage(m)}
                              disabled={streaming}
                              title="Edit message"
                              aria-label="Edit message"
                            >
                              <Pencil size={14} />
                              <span>Edit</span>
                            </button>
                            <button
                              type="button"
                              className="ai-msg-action-btn"
                              onClick={() => handleResendUserMessage(idx)}
                              disabled={streaming}
                              title="Resend message"
                              aria-label="Resend message"
                            >
                              <RefreshCw size={14} />
                              <span>Resend</span>
                            </button>
                          </div>
                        </div>
                      )}

                      {m.role === 'assistant' && !m.streaming && m.text && (
                        <>
                          <div className="ai-msg-actions">
                            <button
                              type="button"
                              className="ai-msg-action-btn"
                              onClick={() => handleCopyText(m.id, m.text)}
                              title="Copy answer"
                            >
                              {copiedId === m.id ? <Check size={14} /> : <Copy size={14} />}
                              <span>{copiedId === m.id ? 'Copied' : 'Copy'}</span>
                            </button>
                            {isLatestAssistant && (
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
                            )}
                          </div>

                          {isLatestAssistant && !streaming && suggestions.length > 0 && (
                            <div className="ai-suggestions-row" aria-label="Suggested follow-ups">
                              {suggestions.slice(0, 3).map((chipText) => (
                                <button
                                  key={chipText}
                                  type="button"
                                  className="ai-suggestion-chip"
                                  onClick={() => submitPrompt(chipText)}
                                >
                                  {chipText}
                                </button>
                              ))}
                            </div>
                          )}
                        </>
                      )}
                    </div>
                  </div>
                );
              })}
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
