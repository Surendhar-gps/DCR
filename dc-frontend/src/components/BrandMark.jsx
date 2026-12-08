export default function BrandMark({ size = 'md' }) {
  const isLarge = size === 'lg';
  return (
    <span className={`doffice-brand${isLarge ? ' is-lg' : ''}`}>
      <span className="doffice-badge" aria-hidden="true">
        <svg viewBox="0 0 28 28" fill="none">
          <rect x="2" y="2" width="24" height="24" rx="7" fill="#111111" stroke="#2563eb" strokeWidth="1.8" />
          <path d="M9 8.5h4.2c3.2 0 5.3 2.1 5.3 5.5s-2.1 5.5-5.3 5.5H9V8.5Z" stroke="#ffffff" strokeWidth="2.1" strokeLinejoin="round" />
          <circle cx="20.5" cy="8.5" r="2" fill="#3b82f6" />
        </svg>
      </span>
      <span className="doffice-wordmark">
        D- <strong>Office</strong>
      </span>
    </span>
  );
}
