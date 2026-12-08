import { useState } from 'react';
import ReactMarkdown from 'react-markdown';
import remarkGfm from 'remark-gfm';
import { Prism as SyntaxHighlighter } from 'react-syntax-highlighter';
import { oneDark, oneLight } from 'react-syntax-highlighter/dist/esm/styles/prism';
import { Check, Copy } from 'lucide-react';
import { useTheme } from '../context/ThemeContext';

function CodeBlock({ language, value }) {
  const { resolvedTheme } = useTheme();
  const [copied, setCopied] = useState(false);
  const langLabel = language || 'code';

  async function handleCopy() {
    try {
      await navigator.clipboard.writeText(value);
      setCopied(true);
      window.setTimeout(() => setCopied(false), 1800);
    } catch {
      // Clipboard API may be unavailable on insecure contexts.
    }
  }

  return (
    <div className="ai-code-block">
      <div className="ai-code-head">
        <span className="ai-code-lang">{langLabel}</span>
        <button
          type="button"
          className="ai-code-copy"
          onClick={handleCopy}
          aria-label={`Copy ${langLabel} code`}
        >
          {copied ? <Check size={13} /> : <Copy size={13} />}
          <span>{copied ? 'Copied' : 'Copy'}</span>
        </button>
      </div>
      <div className="ai-code-scroll">
        <SyntaxHighlighter
          language={language || 'text'}
          style={resolvedTheme === 'dark' ? oneDark : oneLight}
          PreTag="div"
          customStyle={{
            margin: 0,
            padding: '14px 16px',
            background: 'transparent',
            fontSize: '13.5px',
            lineHeight: 1.55,
            fontFamily: 'ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace',
          }}
          codeTagProps={{
            style: {
              fontFamily: 'ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace',
            },
          }}
        >
          {value}
        </SyntaxHighlighter>
      </div>
    </div>
  );
}

export default function AiMarkdown({ content }) {
  return (
    <div className="ai-markdown">
      <ReactMarkdown
        remarkPlugins={[remarkGfm]}
        components={{
          a({ node: _node, ...props }) {
            return <a {...props} target="_blank" rel="noopener noreferrer" />;
          },
          code({ inline, className, children, ...props }) {
            const raw = String(children ?? '').replace(/\n$/, '');
            const match = /language-([a-zA-Z0-9_-]+)/.exec(className || '');
            if (!inline && (match || raw.includes('\n'))) {
              return <CodeBlock language={match ? match[1] : ''} value={raw} />;
            }
            return (
              <code className="ai-inline-code" {...props}>
                {children}
              </code>
            );
          },
        }}
      >
        {content || ''}
      </ReactMarkdown>
    </div>
  );
}
