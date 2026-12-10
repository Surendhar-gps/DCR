import { useEffect, useRef, useState } from "react";
import { Download, Minimize2, RotateCcw } from "lucide-react";
import { compressPdfResource, uploadResource } from "../services/api";
import { useToast } from "../context/ToastContext";
import { MAX_DOCUMENT_SIZE, MAX_PDF_COMPRESS_SIZE, MAX_VIDEO_SIZE } from "../data/academicData";
import "../styles/LearnPage.css";
import "../styles/UploadResourcePage.css";

const ACCEPTED_EXTENSIONS = ".pdf,.ppt,.pptx,.doc,.docx,.mp4";

const PDF_PRESETS = [
  { id: "light", label: "Light", hint: "High quality" },
  { id: "balanced", label: "Balanced", hint: "Recommended" },
  { id: "strong", label: "Strong", hint: "Smallest file" },
];

function formatBytes(bytes) {
  if (!Number.isFinite(bytes) || bytes <= 0) return "0 KB";
  if (bytes >= 1024 * 1024) return `${(bytes / (1024 * 1024)).toFixed(2)} MB`;
  return `${Math.max(1, Math.round(bytes / 1024))} KB`;
}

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
  const [originalFile, setOriginalFile] = useState(null);
  const [compressPreset, setCompressPreset] = useState("balanced");
  const [compressing, setCompressing] = useState(false);
  const [compressProgress, setCompressProgress] = useState(0);
  const [compressionStats, setCompressionStats] = useState(null);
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
    setOriginalFile(null);
    setCompressionStats(null);
    setCompressProgress(0);
    if (fileInputRef.current) {
      fileInputRef.current.value = "";
    }
  }

  function handleFileChange(selectedFile) {
    setError("");
    setSuccess("");
    setCompressionStats(null);
    setCompressProgress(0);

    if (!selectedFile) return;

    const name = selectedFile.name.toLowerCase();
    const isVideo = name.endsWith(".mp4");
    const isPdf = name.endsWith(".pdf");
    const validExtension = ACCEPTED_EXTENSIONS
      .split(",")
      .some((extension) => name.endsWith(extension));

    if (!validExtension) {
      setError("Please select a PDF, PPT, DOC or MP4 file.");
      return;
    }

    const maxSize = isVideo
      ? MAX_VIDEO_SIZE
      : isPdf
        ? MAX_PDF_COMPRESS_SIZE
        : MAX_DOCUMENT_SIZE;
    if (selectedFile.size > maxSize) {
      setError(
        isVideo
          ? "Video size must not exceed 25 MB."
          : isPdf
            ? "PDF size must not exceed 50 MB for compression."
            : "Document size must not exceed 20 MB."
      );
      return;
    }

    setFile(selectedFile);
    setOriginalFile(selectedFile);
    setShowPreview(false);
  }

  async function handleCompressPdf() {
    const source = originalFile || file;
    if (!source || compressing || loading) return;
    setError("");
    setSuccess("");
    setCompressing(true);
    setCompressProgress(12);
    try {
      const res = await compressPdfResource(source, compressPreset, (pct) => {
        setCompressProgress(Math.max(12, pct));
      });
      setFile(res.file);
      setCompressionStats({
        originalSize: res.originalSize,
        compressedSize: res.compressedSize,
        savedPercent: res.savedPercent,
        imagesOptimized: res.imagesOptimized,
        alreadyOptimized: res.alreadyOptimized,
        preset: compressPreset,
      });
      if (res.alreadyOptimized) {
        toast.info("PDF is already compact — kept original file.");
      } else {
        toast.success(
          `Compressed PDF (${formatBytes(res.originalSize)} → ${formatBytes(res.compressedSize)}, saved ${res.savedPercent}%).`
        );
      }
    } catch (err) {
      const msg = err?.message || "Could not compress PDF.";
      setError(msg);
      toast.error(msg);
    } finally {
      setCompressing(false);
    }
  }

  function handleRestoreOriginal() {
    if (!originalFile || compressing || loading) return;
    setFile(originalFile);
    setCompressionStats(null);
    setCompressProgress(0);
    setError("");
    toast.info("Restored original uncompressed PDF.");
  }

  function handleDownloadCompressed() {
    if (!file) return;
    const url = URL.createObjectURL(file);
    const a = document.createElement("a");
    a.href = url;
    a.download = file.name || "compressed.pdf";
    document.body.appendChild(a);
    a.click();
    a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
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

    const isVideo = fileKind(file) === "video";
    const uploadLimit = isVideo ? MAX_VIDEO_SIZE : MAX_DOCUMENT_SIZE;
    if (file.size > uploadLimit) {
      setError(
        isVideo
          ? "Video size must not exceed 25 MB."
          : "Document size exceeds the 20 MB upload limit. Please compress the PDF or choose a smaller file."
      );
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
  const exceedsUploadLimit =
    file && file.size > (kind === "video" ? MAX_VIDEO_SIZE : MAX_DOCUMENT_SIZE);

  return (
    <div className="learn-page upload-page">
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
              <small>
                PDF, PPT, PPTX, DOC, DOCX up to 20 MB (PDFs up to 50 MB can be compressed here) · MP4 up to 25 MB
              </small>
            </div>

            {file && (
              <>
                <div className="upload-selected-file">
                  <span>
                    {file.name} · {formatBytes(file.size)}
                  </span>

                  <div className="upload-selected-buttons">
                    <button
                      type="button"
                      onClick={() => setShowPreview((open) => !open)}
                      disabled={compressing}
                    >
                      {showPreview ? "Hide preview" : "Preview"}
                    </button>

                    <button type="button" onClick={clearFile} disabled={compressing}>
                      Remove
                    </button>
                  </div>
                </div>

                {kind === "pdf" && (
                  <div className="upload-pdf-compress-box">
                    <div className="upload-pdf-compress-head">
                      <div>
                        <strong>Compress PDF</strong>
                        <small>
                          Shrink file size right here while keeping text searchable for Spark AI.
                        </small>
                      </div>

                      <div className="upload-pdf-presets" role="group" aria-label="PDF compression quality">
                        {PDF_PRESETS.map((p) => (
                          <button
                            key={p.id}
                            type="button"
                            className={`upload-pdf-preset-btn${compressPreset === p.id ? " active" : ""}`}
                            onClick={() => setCompressPreset(p.id)}
                            disabled={compressing || loading}
                            title={p.hint}
                          >
                            {p.label}
                          </button>
                        ))}
                      </div>
                    </div>

                    <div className="upload-pdf-compress-actions">
                      <button
                        type="button"
                        className="upload-pdf-compress-btn"
                        onClick={handleCompressPdf}
                        disabled={compressing || loading}
                      >
                        <Minimize2 size={15} />
                        <span>
                          {compressing
                            ? "Compressing PDF..."
                            : compressionStats && !compressionStats.alreadyOptimized
                              ? `Re-compress (${PDF_PRESETS.find((p) => p.id === compressPreset)?.label})`
                              : "Compress PDF"}
                        </span>
                      </button>

                      {compressionStats && !compressionStats.alreadyOptimized && (
                        <>
                          <button
                            type="button"
                            className="upload-pdf-secondary-btn"
                            onClick={handleDownloadCompressed}
                            disabled={compressing || loading}
                          >
                            <Download size={14} />
                            <span>Download</span>
                          </button>
                          <button
                            type="button"
                            className="upload-pdf-secondary-btn"
                            onClick={handleRestoreOriginal}
                            disabled={compressing || loading}
                          >
                            <RotateCcw size={14} />
                            <span>Restore original</span>
                          </button>
                        </>
                      )}
                    </div>

                    {compressing && (
                      <div className="upload-pdf-progress" role="status" aria-live="polite">
                        <div className="upload-pdf-progress-track">
                          <div
                            className="upload-pdf-progress-bar"
                            style={{ width: `${compressProgress}%` }}
                          />
                        </div>
                        <span>
                          {compressProgress < 75
                            ? `Uploading PDF... ${compressProgress}%`
                            : "Optimizing embedded images & streams..."}
                        </span>
                      </div>
                    )}

                    {compressionStats && !compressing && (
                      <div
                        className={`upload-pdf-stats${compressionStats.alreadyOptimized ? " neutral" : ""}`}
                        role="status"
                      >
                        {compressionStats.alreadyOptimized ? (
                          <span>
                            Already compact ({formatBytes(compressionStats.originalSize)}). Kept original file.
                          </span>
                        ) : (
                          <span>
                            Compressed: <strong>{formatBytes(compressionStats.originalSize)}</strong> →{" "}
                            <strong>{formatBytes(compressionStats.compressedSize)}</strong> · Saved{" "}
                            <strong>{compressionStats.savedPercent}%</strong>
                            {compressionStats.imagesOptimized > 0
                              ? ` (${compressionStats.imagesOptimized} image${compressionStats.imagesOptimized === 1 ? "" : "s"} optimized)`
                              : ""}
                          </span>
                        )}
                      </div>
                    )}

                    {exceedsUploadLimit && !compressing && (
                      <p className="upload-pdf-limit-warn">
                        This PDF is currently larger than the 20 MB upload limit. Click Compress PDF above (use Strong for maximum reduction).
                      </p>
                    )}
                  </div>
                )}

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
              disabled={loading || compressing || exceedsUploadLimit}
            >
              {loading ? "Uploading..." : "Upload Resource"}
            </button>
          </div>
        </form>
      </section>
    </div>
  );
}
