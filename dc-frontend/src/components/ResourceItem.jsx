import { useState } from "react";
import { useAuth } from "../context/AuthContext";
import { useResources } from "../context/ResourceContext";
import { useToast } from "../context/ToastContext";
import useResourceFile from "../hooks/useResourceFile";
import ResourceRating from "./ResourceRating";
import UnavailableNotice from "./UnavailableNotice";
import Avatar from "./Avatar";
import "../styles/ResourceAccess.css";
import { formatDate, getFileType, typeClass } from "../utils/resourceMatching";

export default function ResourceItem({ resource }) {
  const { user } = useAuth();
  const { deleteResource } = useResources();
  const toast = useToast();
  const { busy, error, opened, unavailable, preview, download } =
    useResourceFile(resource);
  const [deleting, setDeleting] = useState(false);

  const isUnavailable = resource.available === false || unavailable;
  const metaParts = [resource.subject, resource.originalFilename].filter(Boolean);
  const isOwner = Boolean(
    user?.email &&
      resource.uploaderEmail &&
      user.email.toLowerCase() === resource.uploaderEmail.toLowerCase()
  );

  async function handleDelete() {
    if (!window.confirm(`Delete "${resource.title}"? This action cannot be undone.`)) {
      return;
    }
    try {
      setDeleting(true);
      await deleteResource(resource.id);
      toast.success("Resource deleted.");
    } catch (err) {
      toast.error(err?.message || "Unable to delete this resource.");
    } finally {
      setDeleting(false);
    }
  }

  return (
    <article className="learn-resource-card">
      <div className="learn-resource-top">
        <span className={`learn-kind kind-${typeClass(resource.type)}`}>
          {resource.type || "Resource"}
        </span>
        <span className="learn-file-type">{getFileType(resource)}</span>
      </div>

      <h4 className="learn-resource-title">{resource.title}</h4>

      {metaParts.length > 0 && (
        <p className="learn-resource-meta">{metaParts.join(" · ")}</p>
      )}

      {resource.description && (
        <p className="learn-resource-description">{resource.description}</p>
      )}

      <p className="learn-resource-uploader dc-inline-avatar-row">
        <Avatar src={resource.uploaderAvatarUrl} name={resource.uploaderName || "Student"} size={20} />
        <span>
          Uploaded by {resource.uploaderName || "Student"} ·{" "}
          {formatDate(resource.uploadedAt)}
        </span>
      </p>

      {isUnavailable ? (
        <>
          <UnavailableNotice resource={resource} />
          {isOwner && (
            <div className="learn-resource-actions">
              <button
                type="button"
                className="learn-delete-btn"
                onClick={handleDelete}
                disabled={deleting}
              >
                {deleting ? "Deleting..." : "Delete"}
              </button>
            </div>
          )}
        </>
      ) : (
        <>
          <ResourceRating resourceId={resource.id} nudge={opened} />

          {error && <p className="learn-resource-error">{error}</p>}

          <div className="learn-resource-actions">
            <button type="button" onClick={preview} disabled={busy !== "" || deleting}>
              {busy === "preview" ? "Opening..." : "Preview"}
            </button>

            <button type="button" onClick={download} disabled={busy !== "" || deleting}>
              {busy === "download" ? "Preparing..." : "Download"}
            </button>

            {isOwner && (
              <button
                type="button"
                className="learn-delete-btn"
                onClick={handleDelete}
                disabled={busy !== "" || deleting}
              >
                {deleting ? "Deleting..." : "Delete"}
              </button>
            )}
          </div>
        </>
      )}
    </article>
  );
}
