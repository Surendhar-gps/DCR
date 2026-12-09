import { useCallback, useEffect, useState } from 'react';
import Cropper from 'react-easy-crop';
import { RotateCcw, RotateCw, X, ZoomIn } from 'lucide-react';
import Modal from './Modal';
import { createCompressedBannerFiles } from '../utils/imageCompress';

export default function BannerCropModal({ imageSrc, onCancel, onSave }) {
  const [crop, setCrop] = useState({ x: 0, y: 0 });
  const [zoom, setZoom] = useState(1);
  const [rotation, setRotation] = useState(0);
  const [croppedAreaPixels, setCroppedAreaPixels] = useState(null);
  const [saving, setSaving] = useState(false);
  const [progress, setProgress] = useState(0);
  const [error, setError] = useState('');

  useEffect(() => {
    setCrop({ x: 0, y: 0 });
    setZoom(1);
    setRotation(0);
    setCroppedAreaPixels(null);
    setSaving(false);
    setProgress(0);
    setError('');
  }, [imageSrc]);

  const onCropComplete = useCallback((_, pixels) => {
    setCroppedAreaPixels(pixels);
  }, []);

  async function handleConfirm() {
    if (!imageSrc || saving) return;
    setError('');
    setSaving(true);
    setProgress(12);
    try {
      const { fullFile, thumbFile } = await createCompressedBannerFiles(
        imageSrc,
        croppedAreaPixels,
        rotation
      );
      setProgress(30);
      await onSave({
        fullFile,
        thumbFile,
        onProgress: (pct) => setProgress(Math.max(30, Math.min(99, Math.round(pct)))),
      });
      setProgress(100);
    } catch (err) {
      setError(err?.message || 'Unable to upload banner.');
    } finally {
      setSaving(false);
    }
  }

  return (
    <Modal
      open={Boolean(imageSrc)}
      onClose={onCancel}
      busy={saving}
      className="banner-crop-modal"
      ariaLabelledBy="banner-crop-title"
      zIndex={700}
    >
      <div className="avatar-crop-header">
        <h2 id="banner-crop-title">Crop Group Banner (3:1)</h2>
        <button
          type="button"
          className="dc-icon-close"
          onClick={onCancel}
          disabled={saving}
          aria-label="Close banner cropper"
        >
          <X size={18} />
        </button>
      </div>

      <p style={{ margin: '0 0 10px', fontSize: 13, color: 'var(--text-secondary)' }}>
        Compressed automatically to fast WebP (1200×400 full + 480×160 thumbnail).
      </p>

      <div className="avatar-crop-stage banner-crop-stage">
        {imageSrc && (
          <Cropper
            image={imageSrc}
            crop={crop}
            zoom={zoom}
            rotation={rotation}
            aspect={3 / 1}
            showGrid={false}
            onCropChange={setCrop}
            onZoomChange={setZoom}
            onCropComplete={onCropComplete}
          />
        )}
      </div>

      <div className="avatar-crop-controls">
        <div className="avatar-crop-slider-row">
          <label htmlFor="banner-zoom-slider">
            <ZoomIn size={15} />
            <span>Zoom</span>
          </label>
          <input
            id="banner-zoom-slider"
            type="range"
            min={1}
            max={3}
            step={0.05}
            value={zoom}
            disabled={saving}
            onChange={(e) => setZoom(Number(e.target.value))}
          />
        </div>

        <div className="avatar-crop-rotate-btns">
          <button
            type="button"
            className="dc-btn-secondary"
            onClick={() => setRotation((r) => (r - 90 + 360) % 360)}
            disabled={saving}
          >
            <RotateCcw size={15} /> Rotate Left
          </button>
          <button
            type="button"
            className="dc-btn-secondary"
            onClick={() => setRotation((r) => (r + 90) % 360)}
            disabled={saving}
          >
            <RotateCw size={15} /> Rotate Right
          </button>
        </div>
      </div>

      {saving && (
        <div className="banner-upload-progress" role="status" aria-live="polite">
          <div className="banner-upload-progress-track">
            <div className="banner-upload-progress-bar" style={{ width: `${progress}%` }} />
          </div>
          <span>Uploading banner… {progress}%</span>
        </div>
      )}

      {error && (
        <div className="dc-error" role="alert" style={{ marginTop: 10 }}>
          {error}
        </div>
      )}

      <div className="avatar-crop-footer">
        <button
          type="button"
          className="dc-btn-secondary"
          onClick={onCancel}
          disabled={saving}
        >
          Cancel
        </button>
        <button
          type="button"
          className="dc-btn-primary"
          onClick={handleConfirm}
          disabled={saving}
        >
          {saving ? 'Uploading...' : 'Save Banner'}
        </button>
      </div>
    </Modal>
  );
}
