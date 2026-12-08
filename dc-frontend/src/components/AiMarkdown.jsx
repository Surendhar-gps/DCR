import { useMemo, useState } from 'react';
import ReactMarkdown from 'react-markdown';
import remarkGfm from 'remark-gfm';
import remarkMath from 'remark-math';
import rehypeKatex from 'rehype-katex';
import { Prism as SyntaxHighlighter } from 'react-syntax-highlighter';
import { oneDark, oneLight } from 'react-syntax-highlighter/dist/esm/styles/prism';
import { Check, Copy } from 'lucide-react';
import { useTheme } from '../context/ThemeContext';
import 'katex/dist/katex.min.css';

function escapeCurrencyAndCiteSources(markdown, sources) {
  if (!markdown) return '';
  // Split around fenced code blocks (```...```) and inline code (`...`) so they remain untouched.
  const segments = markdown.split(/(```[\s\S]*?```|`[^`\n]+`)/g);
  return segments
    .map((segment, idx) => {
      if (idx % 2 === 1) return segment;

      // Escape standalone currency values like $50 or $1,250.00 outside math formulas
      // (a single $ followed by digits and optional decimal/comma, not followed by TeX operators before next $)
      let processed = segment.replace(
        /(^|[^\\$])\$(\d[\d,]*(?:\.\d+)?)(?=\s|[.,;:!?)]|$)/g,
        '$1\\$$2'
      );

      if (sources && sources.length > 0) {
        processed = processed.replace(/\[(\d+)\](?!\()/g, (full, numStr) => {
          const n = Number(numStr);
          if (n >= 1 && n <= sources.length) {
            return `[${n}](#doffice-source-${n})`;
          }
          return full;
        });
      }
      return processed;
    })
    .join('');
}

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

export default function AiMarkdown({ content, sources = [], onOpenSource }) {
  const prepared = useMemo(
    () => escapeCurrencyAndCiteSources(content || '', sources),
    [content, sources]
  );

  return (
    <div className="ai-markdown">
      <ReactMarkdown
        remarkPlugins={[remarkGfm, [remarkMath, { singleDollarTextMath: true }]]}
        rehypePlugins={[rehypeKatex]}
        components={{
          a({ node: _node, href = '', children, ...props }) {
            if (href.startsWith('#doffice-source-')) {
              const sourceNum = Number(href.replace('#doffice-source-', ''));
              const src = sources[sourceNum - 1];
              if (src && onOpenSource) {
                const pageHint = src.page ? ` (p. ${src.page})` : '';
                return (
                  <button
                    type="button"
                    className="ai-cite-btn"
                    onClick={() => onOpenSource(src)}
                    title={`Open ${src.title}${pageHint}`}
                  >
                    [{sourceNum}]
                  </button>
                );
              }
              return <span className="ai-cite-plain">[{sourceNum}]</span>;
            }
            if (/^https?:\/\//i.test(href)) {
              return (
                <a {...props} href={href} target="_blank" rel="noopener noreferrer">
                  {children}
                </a>
              );
            }
            return <span>{children}</span>;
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
        {prepared}
      </ReactMarkdown>
    </div>
  );
}
