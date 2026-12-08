import useResourceFile from "../hooks/useResourceFile";
import ResourceRating from "./ResourceRating";
import UnavailableNotice from "./UnavailableNotice";
import "../styles/ResourceAccess.css";
import { formatDate, getFileType, typeClass } from "../utils/resourceMatching";

export default function ResourceItem({ resource }) {
  const { busy, error, opened, unavailable, preview, download } =
    useResourceFile(resource);

  const isUnavailable = resource.available === false || unavailable;
  const metaParts = [resource.subject, resource.originalFilename].filter(Boolean);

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

      <p className="learn-resource-uploader">
        Uploaded by {resource.uploaderName || "Student"} ·{" "}
        {formatDate(resource.uploadedAt)}
      </p>

      {isUnavailable ? (
        <UnavailableNotice resource={resource} />
      ) : (
        <>
          <ResourceRating resourceId={resource.id} nudge={opened} />

          {error && <p className="learn-resource-error">{error}</p>}

          <div className="learn-resource-actions">
            <button type="button" onClick={preview} disabled={busy !== ""}>
              {busy === "preview" ? "Opening..." : "Preview"}
            </button>

            <button type="button" onClick={download} disabled={busy !== ""}>
              {busy === "download" ? "Preparing..." : "Download"}
            </button>
          </div>
        </>
      )}
    </article>
  );
}
