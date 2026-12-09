import { useCallback, useEffect, useState } from 'react';
import Cropper from 'react-easy-crop';
import { RotateCcw, RotateCw, X, ZoomIn } from 'lucide-react';
import Modal from './Modal';
import { createCompressedAvatarFiles } from '../utils/imageCompress';

export default function AvatarCropModal({ imageSrc, onCancel, onSave }) {
  const [crop, setCrop] = useState({ x: 0, y: 0 });
  const [zoom, setZoom] = useState(1);
  const [baseRotation, setBaseRotation] = useState(0);
  const [fineRotation, setFineRotation] = useState(0);
  const [croppedAreaPixels, setCroppedAreaPixels] = useState(null);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');

  useEffect(() => {
    setCrop({ x: 0, y: 0 });
    setZoom(1);
    setBaseRotation(0);
    setFineRotation(0);
    setCroppedAreaPixels(null);
    setSaving(false);
    setError('');
  }, [imageSrc]);

  const totalRotation = baseRotation + fineRotation;

  const onCropComplete = useCallback((_, pixels) => {
    setCroppedAreaPixels(pixels);
  }, []);

  async function handleConfirm() {
    if (!croppedAreaPixels || saving) return;
    setError('');
    setSaving(true);
    try {
      const { largeFile, smallFile } = await createCompressedAvatarFiles(
        imageSrc,
        croppedAreaPixels,
        totalRotation
      );
      await onSave(largeFile, smallFile);
    } catch (err) {
      setError(err?.message || 'Unable to process profile photo.');
    } finally {
      setSaving(false);
    }
  }

  return (
    <Modal
      open={Boolean(imageSrc)}
      onClose={onCancel}
      busy={saving}
      className="avatar-crop-modal"
      ariaLabelledBy="avatar-crop-title"
      zIndex={1000}
    >
      <div className="avatar-crop-header">
        <h2 id="avatar-crop-title">Adjust Profile Photo</h2>
        <button
          type="button"
          className="dc-icon-close"
          onClick={onCancel}
          disabled={saving}
          aria-label="Close photo editor"
        >
          <X size={18} />
        </button>
      </div>

      <div className="avatar-crop-stage">
        {imageSrc && (
          <Cropper
            image={imageSrc}
            crop={crop}
            zoom={zoom}
            rotation={totalRotation}
            aspect={1}
            cropShape="round"
            showGrid={false}
            onCropChange={setCrop}
            onZoomChange={setZoom}
            onCropComplete={onCropComplete}
          />
        )}
      </div>

      <div className="avatar-crop-controls">
        <div className="avatar-crop-slider-row">
          <label htmlFor="avatar-zoom-slider">
            <ZoomIn size={15} />
            <span>Zoom</span>
          </label>
          <input
            id="avatar-zoom-slider"
            type="range"
            min={1}
            max={3}
            step={0.05}
            value={zoom}
            disabled={saving}
            onChange={(e) => setZoom(Number(e.target.value))}
          />
        </div>

        <div className="avatar-crop-slider-row">
          <label htmlFor="avatar-rotate-slider">
            <span>Tilt</span>
          </label>
          <input
            id="avatar-rotate-slider"
            type="range"
            min={-45}
            max={45}
            step={1}
            value={fineRotation}
            disabled={saving}
            onChange={(e) => setFineRotation(Number(e.target.value))}
          />
        </div>

        <div className="avatar-crop-rotate-btns">
          <button
            type="button"
            className="profile-secondary-button"
            onClick={() => setBaseRotation((r) => (r - 90 + 360) % 360)}
            disabled={saving}
          >
            <RotateCcw size={15} /> Rotate Left
          </button>
          <button
            type="button"
            className="profile-secondary-button"
            onClick={() => setBaseRotation((r) => (r + 90) % 360)}
            disabled={saving}
          >
            <RotateCw size={15} /> Rotate Right
          </button>
        </div>
      </div>

      {error && (
        <p className="profile-edit-error" role="alert" style={{ margin: '10px 0 0' }}>
          {error}
        </p>
      )}

      <div className="avatar-crop-footer">
        <button
          type="button"
          className="profile-secondary-button"
          onClick={onCancel}
          disabled={saving}
        >
          Cancel
        </button>
        <button
          type="button"
          className="profile-save-button"
          onClick={handleConfirm}
          disabled={saving}
        >
          {saving ? 'Uploading...' : 'Save Photo'}
        </button>
      </div>
    </Modal>
  );
}
