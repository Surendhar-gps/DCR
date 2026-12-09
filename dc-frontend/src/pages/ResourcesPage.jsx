import { useCallback, useEffect, useMemo, useState } from "react";
import {
  getResources,
  getMyUploads,
  deleteResource,
} from "../services/api";
import { useAuth } from "../context/AuthContext";
import { useToast } from "../context/ToastContext";
import useResourceFile from "../hooks/useResourceFile";
import ResourceRating from "../components/ResourceRating";
import TopRecommended from "../components/TopRecommended";
import Avatar from "../components/Avatar";
import { useAutoRefresh } from "../hooks/useAutoRefresh";
import "../styles/ResourcesPage.css";

function formatDate(date) {
  if (!date) return "Recently uploaded";
  const parsedDate = new Date(date);
  if (Number.isNaN(parsedDate.getTime())) return "Recently uploaded";
  return parsedDate.toLocaleDateString("en-IN", {
    day: "2-digit",
    month: "short",
    year: "numeric",
  });
}

function getFileType(resource) {
  const filename = resource.originalFilename || "";
  const extension = filename.split(".").pop();
  return extension ? extension.toUpperCase() : "FILE";
}

function ResourceCard({ resource, canDelete, deleting, onDelete, disabled }) {
  const { busy, error, opened, preview, download } = useResourceFile(resource);

  return (
    <article className="resource-card">
      <div className="resource-card-top">
        <div className="resource-file-icon" aria-hidden="true">
          <svg viewBox="0 0 24 24">
            <path d="M6 3.75h8l4 4v12.5H6z" />
            <path d="M14 3.75v4h4M9 12h6m-6 3h6" />
          </svg>
        </div>

        <div className="resource-badges">
          <span className="resource-type">{getFileType(resource)}</span>
        </div>
      </div>

      <h3 className="resource-card-title">{resource.title}</h3>

      {resource.originalFilename && (
        <p className="resource-card-subject">{resource.originalFilename}</p>
      )}

      <p className="resource-card-uploader dc-inline-avatar-row">
        <Avatar src={resource.uploaderAvatarUrl} name={resource.uploaderName || "Student"} size={20} />
        <span>Uploaded by {resource.uploaderName || "Student"}</span>
      </p>

      <ResourceRating resourceId={resource.id} nudge={opened} />

      <div className="resource-card-footer">
        <span />
        <time className="resource-date">{formatDate(resource.uploadedAt)}</time>
      </div>

      {error && <p className="resources-error" role="alert">{error}</p>}

      <div className="resource-card-actions">
        <button
          type="button"
          onClick={preview}
          disabled={busy !== "" || disabled}
        >
          {busy === "preview" ? "Opening..." : "Preview"}
        </button>

        <button
          type="button"
          onClick={download}
          disabled={busy !== "" || disabled}
        >
          {busy === "download" ? "Preparing..." : "Download"}
        </button>

        {canDelete && (
          <button
            type="button"
            className="resource-delete-button"
            onClick={() => onDelete(resource)}
            disabled={busy !== "" || disabled}
          >
            {deleting ? "Deleting..." : "Delete"}
          </button>
        )}
      </div>
    </article>
  );
}

export default function ResourcesPage() {
  const { user } = useAuth();
  const toast = useToast();
  const [resources, setResources] = useState([]);
  const [searchTerm, setSearchTerm] = useState("");
  const [activeTab, setActiveTab] = useState("all");
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [actionError, setActionError] = useState("");
  const [activeAction, setActiveAction] = useState(null);

  const loadResources = useCallback(async ({ silent = false } = {}) => {
    try {
      if (!silent) {
        setLoading(true);
        setError("");
      }
      const data = activeTab === "mine" ? await getMyUploads() : await getResources();
      setResources(Array.isArray(data) ? data : []);
    } catch (err) {
      if (!silent) {
        setError(err.message || "Unable to load resources. Please try again.");
      }
    } finally {
      if (!silent) {
        setLoading(false);
      }
    }
  }, [activeTab]);

  useEffect(() => {
    loadResources();
  }, [loadResources]);

  useAutoRefresh(() => loadResources({ silent: true }), {
    intervalMs: 10000,
    scopes: ["resources"],
  });

  const filteredResources = useMemo(() => {
    const normalizedSearch = searchTerm.trim().toLowerCase();
    if (!normalizedSearch) return resources;

    return resources.filter((resource) =>
      [resource.title, resource.originalFilename, resource.uploaderName, resource.subject]
        .filter(Boolean)
        .join(" ")
        .toLowerCase()
        .includes(normalizedSearch)
    );
  }, [resources, searchTerm]);

  async function handleDelete(resource) {
    if (!window.confirm(`Are you sure you want to delete "${resource.title}"?`)) return;

    try {
      setActiveAction(`${resource.id}-delete`);
      setActionError("");
      await deleteResource(resource.id);
      setResources((current) => current.filter((item) => item.id !== resource.id));
      toast.success("Resource deleted.");
    } catch (err) {
      const msg = err.message || "Unable to delete this resource.";
      setActionError(msg);
      toast.error(msg);
    } finally {
      setActiveAction(null);
    }
  }

  return (
    <main className="resources-page">
      <h1 className="resources-title">Stay Updated</h1>

      {activeTab === "all" && !searchTerm.trim() && (
        <section className="top-recommended" aria-labelledby="top-recommended-title">
          <h2 className="subject-title" id="top-recommended-title">
            Top Recommended
          </h2>
          <TopRecommended limit={6} />
        </section>
      )}

      <div className="resources-tabs">
        <button
          type="button"
          className={activeTab === "all" ? "active" : ""}
          onClick={() => { setActiveTab("all"); setSearchTerm(""); }}
        >
          All Resources
        </button>

        <button
          type="button"
          className={activeTab === "mine" ? "active" : ""}
          onClick={() => { setActiveTab("mine"); setSearchTerm(""); }}
        >
          My Uploads
        </button>
      </div>

      <div className="resources-toolbar">
        <label className="resources-search">
          <svg viewBox="0 0 24 24" aria-hidden="true">
            <circle cx="11" cy="11" r="7" />
            <path d="m16 16 4 4" />
          </svg>

          <input
            type="search"
            placeholder="Search resources..."
            value={searchTerm}
            onChange={(event) => setSearchTerm(event.target.value)}
            aria-label="Search resources"
          />
        </label>
      </div>

      {actionError && (
        <p className="resources-error" role="alert">{actionError}</p>
      )}

      {loading ? (
        <div className="resources-empty"><p>Loading resources...</p></div>
      ) : error ? (
        <div className="resources-empty">
          <p>{error}</p>
          <button type="button" onClick={loadResources}>Try Again</button>
        </div>
      ) : filteredResources.length ? (
        <div className="resources-grid" aria-label="Resources">
          {filteredResources.map((resource) => {
            const isOwner =
              activeTab === "mine" ||
              Boolean(
                user?.email &&
                  resource.uploaderEmail &&
                  user.email.toLowerCase() === resource.uploaderEmail.toLowerCase()
              );
            return (
              <ResourceCard
                key={resource.id}
                resource={resource}
                canDelete={isOwner}
                deleting={activeAction === `${resource.id}-delete`}
                onDelete={handleDelete}
                disabled={activeAction !== null}
              />
            );
          })}
        </div>
      ) : (
        <div className="resources-empty">
          <p>{activeTab === "mine" ? "You haven't uploaded any resources yet." : "No resources found."}</p>
          <span>{activeTab === "mine" ? "Your uploaded study materials will appear here." : "Try another search."}</span>
        </div>
      )}
    </main>
  );
}
