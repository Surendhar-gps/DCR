import { memo, useEffect, useState } from 'react';
import { fetchAuthorizedAvatarUrl, resolveSafeMediaUrl } from '../services/api';

const SIZE_MAP = {
  xs: 22,
  sm: 28,
  md: 40,
  lg: 84,
};

function resolveSize(size) {
  if (typeof size === 'number' && Number.isFinite(size)) return size;
  return SIZE_MAP[size] || 32;
}

function computeInitials(name) {
  const clean = (name || '').trim();
  if (!clean) return 'U';
  const parts = clean.split(/\s+/).filter(Boolean);
  if (parts.length === 1) return parts[0].charAt(0).toUpperCase();
  return `${parts[0].charAt(0)}${parts[1].charAt(0)}`.toUpperCase();
}

function isLegacyProtectedAvatar(rawSrc) {
  return typeof rawSrc === 'string' && /^(\/api\/users\/\d+\/avatar)/.test(rawSrc.trim());
}

function AvatarComponent({
  src,
  name = 'User',
  size = 'sm',
  className = '',
  alt,
}) {
  const px = resolveSize(size);
  const safeDirectUrl = isLegacyProtectedAvatar(src) ? '' : resolveSafeMediaUrl(src);
  const [legacyBlobUrl, setLegacyBlobUrl] = useState('');
  const [imgFailed, setImgFailed] = useState(false);

  useEffect(() => {
    setImgFailed(false);
    if (!isLegacyProtectedAvatar(src)) {
      setLegacyBlobUrl('');
      return undefined;
    }
    let active = true;
    fetchAuthorizedAvatarUrl(src).then((url) => {
      if (active) setLegacyBlobUrl(url || '');
    });
    return () => {
      active = false;
    };
  }, [src]);

  const finalSrc = safeDirectUrl || legacyBlobUrl;
  const initials = computeInitials(name);
  const style = {
    width: `${px}px`,
    height: `${px}px`,
    fontSize: `${Math.max(10, Math.round(px * 0.4))}px`,
  };

  if (finalSrc && !imgFailed) {
    return (
      <img
        src={finalSrc}
        width={px}
        height={px}
        alt={alt || `${name} avatar`}
        loading="lazy"
        decoding="async"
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

const Avatar = memo(AvatarComponent);
export default Avatar;
