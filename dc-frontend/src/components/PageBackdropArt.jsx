export default function PageBackdropArt() {
  return (
    <div className="doffice-art-bg" aria-hidden="true">
      <svg
        className="doffice-art-svg"
        viewBox="0 0 1440 900"
        preserveAspectRatio="xMidYMid slice"
        fill="none"
      >
        <defs>
          <radialGradient id="art-blue-glow" cx="50%" cy="50%" r="50%">
            <stop offset="0%" stopColor="rgba(37, 99, 235, 0.14)" />
            <stop offset="100%" stopColor="rgba(37, 99, 235, 0)" />
          </radialGradient>
          <radialGradient id="art-ink-glow" cx="50%" cy="50%" r="50%">
            <stop offset="0%" stopColor="rgba(17, 17, 17, 0.08)" />
            <stop offset="100%" stopColor="rgba(17, 17, 17, 0)" />
          </radialGradient>
          <pattern id="art-stipple" width="18" height="18" patternUnits="userSpaceOnUse">
            <circle cx="2" cy="2" r="1.15" fill="rgba(17, 17, 17, 0.1)" />
          </pattern>
        </defs>

        {/* Soft atmospheric washes */}
        <circle cx="180" cy="170" r="340" fill="url(#art-blue-glow)" />
        <circle cx="1260" cy="720" r="380" fill="url(#art-blue-glow)" />
        <circle cx="960" cy="180" r="280" fill="url(#art-ink-glow)" />

        {/* Subtle artistic stipple accent zones */}
        <circle cx="1240" cy="190" r="175" fill="url(#art-stipple)" opacity="0.55" />
        <circle cx="190" cy="740" r="150" fill="url(#art-stipple)" opacity="0.45" />

        {/* Flowing organic gallery ribbons */}
        <path
          d="M-80 260 C 240 120, 480 420, 860 220 C 1140 70, 1310 210, 1520 120"
          stroke="rgba(37, 99, 235, 0.16)"
          strokeWidth="2.4"
        />
        <path
          d="M-60 295 C 260 155, 500 455, 880 255 C 1160 105, 1330 245, 1540 155"
          stroke="rgba(17, 17, 17, 0.08)"
          strokeWidth="1.5"
        />
        <path
          d="M-100 720 C 220 560, 560 860, 960 660 C 1190 545, 1340 670, 1530 590"
          stroke="rgba(37, 99, 235, 0.14)"
          strokeWidth="2"
        />

        {/* Expressive architectural arcs & circles */}
        <circle cx="1240" cy="190" r="140" stroke="rgba(17, 17, 17, 0.08)" strokeWidth="1.5" />
        <circle cx="1240" cy="190" r="95" stroke="rgba(37, 99, 235, 0.18)" strokeWidth="1.5" strokeDasharray="10 8" />
        <circle cx="170" cy="720" r="115" stroke="rgba(37, 99, 235, 0.15)" strokeWidth="1.6" />

        {/* Artistic diagonal strikeouts / editorial slash lines */}
        <g strokeLinecap="round">
          <line x1="80" y1="150" x2="290" y2="55" stroke="rgba(17, 17, 17, 0.12)" strokeWidth="2.5" />
          <line x1="95" y1="170" x2="255" y2="95" stroke="rgba(37, 99, 235, 0.24)" strokeWidth="2" />

          <line x1="1120" y1="780" x2="1370" y2="660" stroke="rgba(17, 17, 17, 0.12)" strokeWidth="2.6" />
          <line x1="1155" y1="800" x2="1340" y2="710" stroke="rgba(37, 99, 235, 0.25)" strokeWidth="2" />

          <line x1="590" y1="70" x2="730" y2="28" stroke="rgba(37, 99, 235, 0.16)" strokeWidth="1.8" />
          <line x1="650" y1="840" x2="830" y2="775" stroke="rgba(17, 17, 17, 0.09)" strokeWidth="2" />
        </g>
      </svg>
    </div>
  );
}
