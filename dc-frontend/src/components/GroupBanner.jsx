import { useEffect, useId, useState } from 'react';
import { Lock } from 'lucide-react';
import { fetchGroupBannerBlobUrl } from '../services/api';

function hashStr(str) {
  let h = 0;
  for (let i = 0; i < str.length; i += 1) {
    h = (Math.imul(31, h) + str.charCodeAt(i)) | 0;
  }
  return Math.abs(h);
}

const FALLBACK_PAIRS = [
  ['#1d4ed8', '#38bdf8'],
  ['#4338ca', '#60a5fa'],
  ['#0f766e', '#2dd4bf'],
  ['#047857', '#34d399'],
  ['#6d28d9', '#a78bfa'],
  ['#be123c', '#fb7185'],
  ['#b45309', '#fbbf24'],
  ['#0369a1', '#22d3ee'],
];

function PatternOverlay({ pattern, uid }) {
  switch (pattern) {
    case 'dots':
      return (
        <svg className="group-banner-svg" viewBox="0 0 360 120" preserveAspectRatio="xMidYMid slice" aria-hidden="true">
          <defs>
            <pattern id={`dots-${uid}`} width="20" height="20" patternUnits="userSpaceOnUse">
              <circle cx="4" cy="4" r="1.6" fill="rgba(255,255,255,0.22)" />
            </pattern>
          </defs>
          <rect width="360" height="120" fill={`url(#dots-${uid})`} />
        </svg>
      );
    case 'grid':
      return (
        <svg className="group-banner-svg" viewBox="0 0 360 120" preserveAspectRatio="xMidYMid slice" aria-hidden="true">
          <defs>
            <pattern id={`grid-${uid}`} width="24" height="24" patternUnits="userSpaceOnUse">
              <path d="M 24 0 L 0 0 0 24" fill="none" stroke="rgba(255,255,255,0.16)" strokeWidth="1" />
            </pattern>
          </defs>
          <rect width="360" height="120" fill={`url(#grid-${uid})`} />
        </svg>
      );
    case 'waves':
      return (
        <svg className="group-banner-svg" viewBox="0 0 360 120" preserveAspectRatio="none" aria-hidden="true">
          <path d="M0 78 Q90 38 180 78 T360 72 L360 120 L0 120 Z" fill="rgba(255,255,255,0.14)" />
          <path d="M0 96 Q110 56 220 96 T360 88 L360 120 L0 120 Z" fill="rgba(255,255,255,0.12)" />
        </svg>
      );
    case 'rings':
      return (
        <svg className="group-banner-svg" viewBox="0 0 360 120" preserveAspectRatio="xMidYMid slice" aria-hidden="true">
          <circle cx="305" cy="24" r="46" fill="none" stroke="rgba(255,255,255,0.22)" strokeWidth="1.5" />
          <circle cx="305" cy="24" r="76" fill="none" stroke="rgba(255,255,255,0.12)" strokeWidth="1.5" />
          <circle cx="52" cy="108" r="54" fill="rgba(255,255,255,0.08)" />
        </svg>
      );
    default:
      return (
        <svg className="group-banner-svg" viewBox="0 0 360 120" preserveAspectRatio="xMidYMid slice" aria-hidden="true">
          <defs>
            <pattern id={`diag-${uid}`} width="18" height="18" patternUnits="userSpaceOnUse" patternTransform="rotate(35)">
              <line x1="0" y1="0" x2="0" y2="18" stroke="rgba(255,255,255,0.16)" strokeWidth="2" />
            </pattern>
          </defs>
          <rect width="360" height="120" fill={`url(#diag-${uid})`} />
        </svg>
      );
  }
}

export default function GroupBanner({
  group,
  variant = 'compact',
  title = '',
  subtitle = '',
  actions = null,
}) {
  const uid = useId().replace(/:/g, '');
  const [customUrl, setCustomUrl] = useState('');

  useEffect(() => {
    let active = true;
    let objectUrl = null;

    if (group?.hasCustomBanner && group?.id) {
      fetchGroupBannerBlobUrl(group.id)
        .then((url) => {
          if (!active) {
            if (url) URL.revokeObjectURL(url);
            return;
          }
          objectUrl = url || '';
          setCustomUrl(objectUrl);
        })
        .catch(() => {
          if (active) setCustomUrl('');
        });
    } else {
      setCustomUrl('');
    }

    return () => {
      active = false;
      if (objectUrl) URL.revokeObjectURL(objectUrl);
    };
  }, [group?.id, group?.hasCustomBanner, group?.bannerSeed]);

  const fallbackIdx = hashStr(group?.name || 'D-Office') % FALLBACK_PAIRS.length;
  const c1 = group?.bannerColor1 || FALLBACK_PAIRS[fallbackIdx][0];
  const c2 = group?.bannerColor2 || FALLBACK_PAIRS[fallbackIdx][1];
  const pattern = group?.bannerPattern || 'waves';

  return (
    <div
      className={`group-banner is-${variant}`}
      style={{
        background: `linear-gradient(135deg, ${c1}, ${c2})`,
      }}
    >
      {customUrl ? (
        <img className="group-banner-img" src={customUrl} alt={`${group?.name || 'Group'} banner`} />
      ) : (
        <PatternOverlay pattern={pattern} uid={uid} />
      )}

      {(title || group?.privateGroup || actions) && (
        <div className="group-banner-overlay">
          <div className="group-banner-text">
            {group?.privateGroup && (
              <span className="group-banner-badge">
                <Lock size={11} />
                <span>{group?.locked ? 'Private · Locked' : 'Private'}</span>
              </span>
            )}
            {title && <strong>{title}</strong>}
            {subtitle && <small>{subtitle}</small>}
          </div>
          {actions && <div className="group-banner-actions">{actions}</div>}
        </div>
      )}
    </div>
  );
}
