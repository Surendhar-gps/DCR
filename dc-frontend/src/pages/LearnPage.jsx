import { Component, useMemo, useState } from "react";
import { Link } from "react-router-dom";
import useAllResources from "../hooks/useAllResources";
import ResourceItem from "../components/ResourceItem";
import NoResultsRequest from "../components/NoResultsRequest";
import "../styles/LearnPage.css";

function LearnPageContent() {
  const { resources, loading, error, reload } = useAllResources();
  const [search, setSearch] = useState("");

  const searchTerm = search.trim().toLowerCase();

  const visibleResources = useMemo(() => {
    if (!searchTerm) return resources;

    return resources.filter((resource) => {
      const text = [
        resource.title,
        resource.originalFilename,
        resource.subject,
        resource.type,
        resource.description,
        resource.uploaderName,
      ]
        .filter(Boolean)
        .join(" ")
        .toLowerCase();

      return searchTerm.split(/\s+/).every((word) => text.includes(word));
    });
  }, [resources, searchTerm]);

  return (
    <main className="learn-page">
      <section className="learn-heading">
        <div>
          <span className="learn-eyebrow">RESOURCE LIBRARY</span>
          <h1>Learn</h1>
          <p>Browse, preview, download, and rate shared resources in one place.</p>
        </div>

        <Link to="/upload" className="learn-clear-search" style={{ textDecoration: "none" }}>
          + Upload Resource
        </Link>
      </section>

      <section className="learn-search-section">
        <label className="learn-search">
          <svg viewBox="0 0 24 24" aria-hidden="true">
            <circle cx="11" cy="11" r="7" />
            <path d="m16 16 4 4" />
          </svg>

          <input
            type="search"
            placeholder="Search resources by name, filename, or uploader..."
            value={search}
            onChange={(event) => setSearch(event.target.value)}
            aria-label="Search all resources"
          />
        </label>
      </section>

      {error && (
        <div className="learn-status" role="alert">
          <span>{error}</span>
          <button type="button" onClick={reload}>
            Try Again
          </button>
        </div>
      )}

      {loading && !error && (
        <p className="learn-status-text">Loading resources...</p>
      )}

      <section className="learn-results">
        <div className="learn-results-heading">
          <div>
            <span className="learn-eyebrow">
              {searchTerm ? "SEARCH RESULTS" : "ALL RESOURCES"}
            </span>
            <h2>
              {searchTerm
                ? `Results for “${search.trim()}”`
                : `${visibleResources.length} Available ${visibleResources.length === 1 ? "Resource" : "Resources"}`}
            </h2>
          </div>

          {searchTerm && (
            <button
              type="button"
              className="learn-clear-search"
              onClick={() => setSearch("")}
            >
              Clear search
            </button>
          )}
        </div>

        {visibleResources.length ? (
          <div className="learn-resource-grid">
            {visibleResources.map((resource) => (
              <ResourceItem resource={resource} key={resource.id} />
            ))}
          </div>
        ) : (
          !loading &&
          !error &&
          (searchTerm ? (
            <NoResultsRequest query={search} />
          ) : (
            <div className="learn-empty">
              <span>No resources uploaded yet</span>
              <p>Upload the first study file using the Upload tab.</p>
            </div>
          ))
        )}
      </section>
    </main>
  );
}

class LearnErrorBoundary extends Component {
  constructor(props) {
    super(props);
    this.state = { error: null };
  }

  static getDerivedStateFromError(error) {
    return { error };
  }

  componentDidCatch(error, info) {
    console.error("Learn page crashed:", error, info);
  }

  render() {
    if (this.state.error) {
      return (
        <main className="learn-page">
          <div className="learn-status" role="alert">
            <span>
              The Learn page hit an error: {String(this.state.error.message)}
            </span>
            <button type="button" onClick={() => window.location.reload()}>
              Reload
            </button>
          </div>
        </main>
      );
    }

    return this.props.children;
  }
}

export default function LearnPage() {
  return (
    <LearnErrorBoundary>
      <LearnPageContent />
    </LearnErrorBoundary>
  );
}
