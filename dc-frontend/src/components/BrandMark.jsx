export default function BrandMark({ size = 'md' }) {
  const isLarge = size === 'lg';
  return (
    <span className={`doffice-brand${isLarge ? ' is-lg' : ''}`}>
      <span className="doffice-wordmark">
        D- <strong>Office</strong>
      </span>
    </span>
  );
}
