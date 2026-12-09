import { useEffect, useState } from 'react';
import { fetchAuthorizedAvatarUrl } from '../services/api';

function computeInitials(name) {
  const clean = (name || '').trim();
  if (!clean) return 'U';
  const parts = clean.split(/\s+/).filter(Boolean);
  if (parts.length === 1) return parts[0].charAt(0).toUpperCase();
  return `${parts[0].charAt(0)}${parts[1].charAt(0)}`.toUpperCase();
}

export default function Avatar({
  src,
  name = 'User',
  size = 32,
  className = '',
  alt,
}) {
  const [resolvedUrl, setResolvedUrl] = useState(() =>
    src && (src.startsWith('data:') || src.startsWith('blob:')) ? src : ''
  );
  const [imgFailed, setImgFailed] = useState(false);

  useEffect(() => {
    let active = true;
    setImgFailed(false);
    if (!src) {
      setResolvedUrl('');
      return undefined;
    }
    if (src.startsWith('data:') || src.startsWith('blob:')) {
      setResolvedUrl(src);
      return undefined;
    }
    fetchAuthorizedAvatarUrl(src).then((url) => {
      if (active) {
        setResolvedUrl(url || '');
      }
    });
    return () => {
      active = false;
    };
  }, [src]);

  const initials = computeInitials(name);
  const style = {
    width: `${size}px`,
    height: `${size}px`,
    fontSize: `${Math.max(11, Math.round(size * 0.4))}px`,
  };

  if (resolvedUrl && !imgFailed) {
    return (
      <img
        src={resolvedUrl}
        alt={alt || `${name} avatar`}
        loading="lazy"
        className={`dc-avatar dc-avatar-img${className ? ` ${className}` : ''}`}
        style={style}
        onError={() => setImgFailed(true)}
      />
    );
  }

  return (
    <span
      className={`dc-avatar dc-avatar-fallback${className ? ` ${className}` : ''}`}
      style={style}
      aria-label={alt || `${name} avatar`}
    >
      {initials}
    </span>
  );
}
