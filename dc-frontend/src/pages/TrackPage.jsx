import { useMemo } from "react";
import {
  ResponsiveContainer,
  PieChart,
  Pie,
  Cell,
  Tooltip,
  BarChart,
  Bar,
  XAxis,
  YAxis,
  CartesianGrid,
} from "recharts";
import { useResources } from "../context/ResourceContext";
import { useTheme } from "../context/ThemeContext";
import "../styles/LearnPage.css";
import "../styles/TrackPage.css";

const LIGHT_FORMAT_STYLES = {
  pdf: { label: "PDF", color: "#0f172a" },
  doc: { label: "Word Docs", color: "#2563eb" },
  ppt: { label: "Slides", color: "#64748b" },
  mp4: { label: "Videos", color: "#0ea5e9" },
  other: { label: "Other", color: "#cbd5e1" },
};

const DARK_FORMAT_STYLES = {
  pdf: { label: "PDF", color: "#f8fafc" },
  doc: { label: "Word Docs", color: "#60a5fa" },
  ppt: { label: "Slides", color: "#94a3b8" },
  mp4: { label: "Videos", color: "#38bdf8" },
  other: { label: "Other", color: "#475569" },
};

function formatKey(filename) {
  const ext = (filename || "").split(".").pop().toLowerCase();
  if (ext === "pdf") return "pdf";
  if (ext === "doc" || ext === "docx") return "doc";
  if (ext === "ppt" || ext === "pptx") return "ppt";
  if (ext === "mp4") return "mp4";
  return "other";
}

function startOfWeek(date) {
  const d = new Date(date);
  d.setHours(0, 0, 0, 0);
  d.setDate(d.getDate() - ((d.getDay() + 6) % 7));
  return d;
}

const WEEKS = 6;

export default function TrackPage() {
  const { myUploads = [], resources = [], loading, error } = useResources();
  const { resolvedTheme } = useTheme();
  const isDark = resolvedTheme === "dark";
  const formatStyles = isDark ? DARK_FORMAT_STYLES : LIGHT_FORMAT_STYLES;

  const totalSizeMb = useMemo(() => {
    const bytes = myUploads.reduce((sum, item) => sum + (Number(item.fileSize) || 0), 0);
    return (bytes / (1024 * 1024)).toFixed(1);
  }, [myUploads]);

  const breakdown = useMemo(() => {
    const counts = new Map();

    myUploads.forEach((item) => {
      const key = formatKey(item.originalFilename);
      counts.set(key, (counts.get(key) || 0) + 1);
    });

    return [...counts.entries()].map(([key, value]) => ({
      name: formatStyles[key]?.label || key,
      value,
      color: formatStyles[key]?.color || formatStyles.other.color,
    }));
  }, [myUploads, formatStyles]);

  const weekly = useMemo(() => {
    const thisWeek = startOfWeek(new Date());

    const buckets = Array.from({ length: WEEKS }, (_, index) => {
      const start = new Date(thisWeek);
      start.setDate(start.getDate() - (WEEKS - 1 - index) * 7);

      return {
        start,
        label: start.toLocaleDateString("en-GB", {
          day: "2-digit",
          month: "short",
        }),
        uploads: 0,
      };
    });

    myUploads.forEach((item) => {
      const uploaded = new Date(item.uploadedAt);
      if (Number.isNaN(uploaded.getTime())) return;

      const weekStart = startOfWeek(uploaded).getTime();
      const bucket = buckets.find((entry) => entry.start.getTime() === weekStart);
      if (bucket) bucket.uploads += 1;
    });

    return buckets;
  }, [myUploads]);

  const stats = [
    {
      title: "My Uploads",
      value: String(myUploads.length),
      subtitle: "Resources shared by you",
    },
    {
      title: "Library Total",
      value: String(resources.length),
      subtitle: "Available across the app",
    },
    {
      title: "Total Volume",
      value: `${totalSizeMb} MB`,
      subtitle: `${breakdown.length} file ${breakdown.length === 1 ? "format" : "formats"}`,
    },
  ];

  return (
    <main className="learn-page track-page">
      <section className="learn-heading">
        <div>
          <h1>Track</h1>
          <p>Your shared resources and upload activity.</p>
        </div>
      </section>

      {error && (
        <div className="learn-status" role="alert">
          <span>{String(error)}</span>
        </div>
      )}

      {loading && !error && (
        <p className="learn-status-text">Loading your activity...</p>
      )}

      <section className="track-stats">
        {stats.map((item) => (
          <article className="track-stat-card" key={item.title}>
            <span className="track-stat-label">{item.title}</span>
            <strong className="track-stat-value">{item.value}</strong>
            <span className="track-stat-sub">{item.subtitle}</span>
          </article>
        ))}
      </section>

      <section className="track-grid">
        <article className="track-panel">
          <div className="track-panel-heading">
            <h3>Upload Breakdown</h3>
            <p>Your shared files by format.</p>
          </div>

          {breakdown.length ? (
            <div className="donut-layout">
              <div className="donut-chart">
                <ResponsiveContainer width="100%" height="100%">
                  <PieChart>
                    <Pie
                      data={breakdown}
                      dataKey="value"
                      nameKey="name"
                      cx="50%"
                      cy="50%"
                      innerRadius={62}
                      outerRadius={88}
                      paddingAngle={4}
                      stroke="none"
                    >
                      {breakdown.map((entry) => (
                        <Cell key={entry.name} fill={entry.color} />
                      ))}
                    </Pie>
                    <Tooltip
                      contentStyle={{
                        backgroundColor: isDark ? "#172033" : "#ffffff",
                        borderColor: isDark ? "#273244" : "#e2e8f0",
                        borderRadius: "10px",
                        color: isDark ? "#f8fafc" : "#0f172a",
                      }}
                    />
                  </PieChart>
                </ResponsiveContainer>

                <div className="donut-center">
                  <strong>{myUploads.length}</strong>
                  <span>Total</span>
                </div>
              </div>

              <div className="donut-legend">
                {breakdown.map((item) => (
                  <div className="legend-item" key={item.name}>
                    <span
                      className="legend-dot"
                      style={{ background: item.color }}
                    />
                    <div>
                      <span>{item.name}</span>
                      <strong>{item.value}</strong>
                    </div>
                  </div>
                ))}
              </div>
            </div>
          ) : (
            <div className="track-empty">
              <span>No uploads yet</span>
              <p>Upload a resource and it will show up here.</p>
            </div>
          )}
        </article>

        <article className="track-panel">
          <div className="track-panel-heading">
            <h3>Weekly Uploads</h3>
            <p>Files you uploaded in the last {WEEKS} weeks.</p>
          </div>

          {myUploads.length ? (
            <div className="track-chart">
              <ResponsiveContainer width="100%" height="100%">
                <BarChart
                  data={weekly}
                  margin={{ top: 12, right: 8, left: -18, bottom: 0 }}
                >
                  <CartesianGrid
                    strokeDasharray="3 3"
                    vertical={false}
                    stroke={isDark ? "#273244" : "#e2e8f0"}
                  />
                  <XAxis
                    dataKey="label"
                    axisLine={false}
                    tickLine={false}
                    tick={{ fill: isDark ? "#94a3b8" : "#64748b", fontSize: 11 }}
                  />
                  <YAxis
                    allowDecimals={false}
                    axisLine={false}
                    tickLine={false}
                    tick={{ fill: isDark ? "#94a3b8" : "#64748b", fontSize: 11 }}
                  />
                  <Tooltip
                    contentStyle={{
                      backgroundColor: isDark ? "#172033" : "#ffffff",
                      borderColor: isDark ? "#273244" : "#e2e8f0",
                      borderRadius: "10px",
                      color: isDark ? "#f8fafc" : "#0f172a",
                    }}
                  />
                  <Bar
                    dataKey="uploads"
                    name="Uploads"
                    fill={isDark ? "#60a5fa" : "#2563eb"}
                    radius={[6, 6, 0, 0]}
                  />
                </BarChart>
              </ResponsiveContainer>
            </div>
          ) : (
            <div className="track-empty">
              <span>No uploads yet</span>
              <p>Your weekly uploads will be charted here.</p>
            </div>
          )}
        </article>
      </section>
    </main>
  );
}
