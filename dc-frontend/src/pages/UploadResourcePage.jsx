import { useEffect, useRef, useState } from "react";
import { uploadResource } from "../services/api";
import { useToast } from "../context/ToastContext";
import { MAX_DOCUMENT_SIZE, MAX_VIDEO_SIZE } from "../data/academicData";
import "../styles/LearnPage.css";
import "../styles/UploadResourcePage.css";

const ACCEPTED_EXTENSIONS = ".pdf,.ppt,.pptx,.doc,.docx,.mp4";

function fileKind(file) {
  const name = (file?.name || "").toLowerCase();
  if (name.endsWith(".mp4")) return "video";
  if (name.endsWith(".pdf")) return "pdf";
  return "other";
}

export default function UploadResourcePage({ onUpload, onCancel }) {
  const fileInputRef = useRef(null);
  const toast = useToast();

  const [title, setTitle] = useState("");
  const [file, setFile] = useState(null);
  const [previewUrl, setPreviewUrl] = useState("");
  const [showPreview, setShowPreview] = useState(false);
  const [dragging, setDragging] = useState(false);
  const [loading, setLoading] = useState(false);
  const [success, setSuccess] = useState("");
  const [error, setError] = useState("");

  useEffect(() => {
    if (!file) {
      setPreviewUrl("");
      setShowPreview(false);
      return undefined;
    }

    const url = URL.createObjectURL(file);
    setPreviewUrl(url);

    return () => URL.revokeObjectURL(url);
  }, [file]);

  function clearFile() {
    setFile(null);
    if (fileInputRef.current) {
      fileInputRef.current.value = "";
    }
  }

  function handleFileChange(selectedFile) {
    setError("");
    setSuccess("");

    if (!selectedFile) return;

    const name = selectedFile.name.toLowerCase();
    const isVideo = name.endsWith(".mp4");
    const validExtension = ACCEPTED_EXTENSIONS
      .split(",")
      .some((extension) => name.endsWith(extension));

    if (!validExtension) {
      setError("Please select a PDF, PPT, DOC or MP4 file.");
      return;
    }

    const maxSize = isVideo ? MAX_VIDEO_SIZE : MAX_DOCUMENT_SIZE;
    if (selectedFile.size > maxSize) {
      setError(
        isVideo
          ? "Video size must not exceed 25 MB."
          : "Document size must not exceed 25 MB."
      );
      return;
    }

    setFile(selectedFile);
    setShowPreview(false);
  }

  async function handleSubmit(event) {
    event.preventDefault();
    setError("");
    setSuccess("");

    if (!title.trim()) {
      setError("Please enter the name of the resource.");
      return;
    }

    if (!file) {
      setError("Please choose a file in the resource area.");
      return;
    }

    try {
      setLoading(true);
      const result = await uploadResource({ title: title.trim(), file });

      if (onUpload) {
        onUpload(result);
      }

      const msg = result?.message || "Resource uploaded successfully!";
      setSuccess(msg);
      toast.success(msg);
      setTitle("");
      clearFile();
    } catch (err) {
      const msg = err.message || "Upload failed. Please try again.";
      setError(msg);
      toast.error(msg);
    } finally {
      setLoading(false);
    }
  }

  function handleCancel() {
    if (onCancel) {
      onCancel();
    } else {
      window.history.back();
    }
  }

  const kind = fileKind(file);

  return (
    <main className="learn-page upload-page">
      <section className="learn-heading">
        <div>
          <span className="learn-eyebrow">SHARE RESOURCES</span>
          <h1>Upload</h1>
          <p>Enter the resource name and drop or select your file to share.</p>
        </div>
      </section>

      <section className="learn-explorer upload-card">
        <div className="learn-section-heading">
          <div>
            <span className="learn-eyebrow">QUICK UPLOAD</span>
            <h2>Share a resource</h2>
            <p>Add a clear resource name and upload your document or video.</p>
          </div>
        </div>

        <form className="upload-form" onSubmit={handleSubmit}>
          <label className="upload-field">
            <span>Name of the Resource *</span>
            <input
              className="upload-control"
              type="text"
              value={title}
              onChange={(e) => setTitle(e.target.value)}
              placeholder="Enter resource name"
              maxLength={180}
              required
            />
          </label>

          <div className="upload-field">
            <span>Resource Area *</span>

            <div
              className={`upload-drop-zone ${dragging ? "dragging" : ""}`}
              onDragOver={(e) => {
                e.preventDefault();
                setDragging(true);
              }}
              onDragLeave={() => setDragging(false)}
              onDrop={(e) => {
                e.preventDefault();
                setDragging(false);
                handleFileChange(e.dataTransfer.files[0]);
              }}
              onClick={() => fileInputRef.current?.click()}
              role="button"
              tabIndex={0}
              onKeyDown={(e) => {
                if (e.key === "Enter" || e.key === " ") {
                  e.preventDefault();
                  fileInputRef.current?.click();
                }
              }}
            >
              <input
                ref={fileInputRef}
                type="file"
                accept={ACCEPTED_EXTENSIONS}
                hidden
                onChange={(e) => handleFileChange(e.target.files[0])}
              />

              <span className="upload-drop-icon" aria-hidden="true">
                ↑
              </span>
              <strong>Click to browse or drag your resource here</strong>
              <small>PDF, PPT, PPTX, DOC, DOCX, MP4 up to 25 MB</small>
            </div>

            {file && (
              <>
                <div className="upload-selected-file">
                  <span>
                    {file.name} · {(file.size / (1024 * 1024)).toFixed(2)} MB
                  </span>

                  <div className="upload-selected-buttons">
                    <button
                      type="button"
                      onClick={() => setShowPreview((open) => !open)}
                    >
                      {showPreview ? "Hide preview" : "Preview"}
                    </button>

                    <button type="button" onClick={clearFile}>
                      Remove
                    </button>
                  </div>
                </div>

                {showPreview && previewUrl && (
                  <div className="upload-preview">
                    {kind === "video" && (
                      <video
                        src={previewUrl}
                        controls
                        preload="metadata"
                        playsInline
                      />
                    )}

                    {kind === "pdf" && (
                      <iframe src={previewUrl} title="PDF preview" />
                    )}

                    {kind === "other" && (
                      <p className="upload-preview-note">
                        Browser preview is unavailable for this file format,
                        but it will upload and download normally.
                      </p>
                    )}
                  </div>
                )}
              </>
            )}
          </div>

          {error && (
            <div className="upload-error-message" role="alert">
              {error}
            </div>
          )}

          {success && (
            <div className="upload-success-message" role="status">
              {success}
            </div>
          )}

          <div className="upload-actions">
            <button
              type="button"
              className="upload-cancel-button"
              onClick={handleCancel}
              disabled={loading}
            >
              Cancel
            </button>

            <button
              type="submit"
              className="upload-submit-button"
              disabled={loading}
            >
              {loading ? "Uploading..." : "Upload Resource"}
            </button>
          </div>
        </form>
      </section>
    </main>
  );
}
