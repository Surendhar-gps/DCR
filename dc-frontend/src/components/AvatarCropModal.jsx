import { useCallback, useState } from 'react';
import Cropper from 'react-easy-crop';
import { RotateCcw, RotateCw, X, ZoomIn } from 'lucide-react';

function createImage(url) {
  return new Promise((resolve, reject) => {
    const img = new Image();
    img.addEventListener('load', () => resolve(img));
    img.addEventListener('error', (err) => reject(err));
    img.src = url;
  });
}

function getRadianAngle(deg) {
  return (deg * Math.PI) / 180;
}

function rotateSize(width, height, rotation) {
  const rotRad = getRadianAngle(rotation);
  return {
    width: Math.abs(Math.cos(rotRad) * width) + Math.abs(Math.sin(rotRad) * height),
    height: Math.abs(Math.sin(rotRad) * width) + Math.abs(Math.cos(rotRad) * height),
  };
}

async function getCroppedSquareFile(imageSrc, pixelCrop, rotation) {
  const image = await createImage(imageSrc);
  const canvas = document.createElement('canvas');
  const ctx = canvas.getContext('2d');

  const rotRad = getRadianAngle(rotation);
  const { width: bBoxWidth, height: bBoxHeight } = rotateSize(image.width, image.height, rotation);

  canvas.width = bBoxWidth;
  canvas.height = bBoxHeight;

  ctx.translate(bBoxWidth / 2, bBoxHeight / 2);
  ctx.rotate(rotRad);
  ctx.translate(-image.width / 2, -image.height / 2);
  ctx.drawImage(image, 0, 0);

  const outSize = 512;
  const outputCanvas = document.createElement('canvas');
  outputCanvas.width = outSize;
  outputCanvas.height = outSize;
  const outCtx = outputCanvas.getContext('2d');
  outCtx.imageSmoothingEnabled = true;
  outCtx.imageSmoothingQuality = 'high';

  outCtx.drawImage(
    canvas,
    pixelCrop.x,
    pixelCrop.y,
    pixelCrop.width,
    pixelCrop.height,
    0,
    0,
    outSize,
    outSize
  );

  const toBlob = (mime, quality) =>
    new Promise((resolve) => outputCanvas.toBlob(resolve, mime, quality));

  let blob = await toBlob('image/webp', 0.88);
  let ext = 'webp';
  if (!blob || blob.type !== 'image/webp') {
    blob = await toBlob('image/jpeg', 0.88);
    ext = 'jpg';
  }
  if (!blob) {
    throw new Error('Could not export cropped profile photo.');
  }
  return new File([blob], `avatar.${ext}`, { type: blob.type || 'image/jpeg' });
}

export default function AvatarCropModal({ imageSrc, onCancel, onSave }) {
  const [crop, setCrop] = useState({ x: 0, y: 0 });
  const [zoom, setZoom] = useState(1);
  const [baseRotation, setBaseRotation] = useState(0);
  const [fineRotation, setFineRotation] = useState(0);
  const [croppedAreaPixels, setCroppedAreaPixels] = useState(null);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');

  const totalRotation = baseRotation + fineRotation;

  const onCropComplete = useCallback((_, pixels) => {
    setCroppedAreaPixels(pixels);
  }, []);

  async function handleConfirm() {
    if (!croppedAreaPixels || saving) return;
    setError('');
    setSaving(true);
    try {
      const file = await getCroppedSquareFile(imageSrc, croppedAreaPixels, totalRotation);
      await onSave(file);
    } catch (err) {
      setError(err?.message || 'Unable to process profile photo.');
      setSaving(false);
    }
  }

  return (
    <div
      className="avatar-crop-backdrop"
      role="presentation"
      onMouseDown={(e) => {
        if (e.target === e.currentTarget && !saving) onCancel();
      }}
    >
      <section className="avatar-crop-modal" role="dialog" aria-modal="true" aria-labelledby="avatar-crop-title">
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
      </section>
    </div>
  );
}
