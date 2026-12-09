export function loadImageElement(src) {
  return new Promise((resolve, reject) => {
    const img = new Image();
    img.onload = () => resolve(img);
    img.onerror = () => reject(new Error('Could not decode selected image.'));
    img.src = src;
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

function canvasToBlob(canvas, mime, quality) {
  return new Promise((resolve) => canvas.toBlob(resolve, mime, quality));
}

async function encodeWithinBudget(canvas, baseName, startQuality, maxBytes) {
  let q = startQuality;
  let blob = await canvasToBlob(canvas, 'image/webp', q);
  let mime = 'image/webp';
  let ext = 'webp';

  if (!blob || blob.type !== 'image/webp') {
    mime = 'image/jpeg';
    ext = 'jpg';
    blob = await canvasToBlob(canvas, mime, q);
  }

  while (blob && blob.size > maxBytes && q > 0.45) {
    q = Math.max(0.45, q - 0.1);
    blob = await canvasToBlob(canvas, mime, q);
  }

  if (!blob) {
    throw new Error('Could not compress image.');
  }
  return new File([blob], `${baseName}.${ext}`, { type: blob.type || mime });
}

function renderCroppedCanvas(rotatedSourceCanvas, pixelCrop, outW, outH) {
  const output = document.createElement('canvas');
  output.width = outW;
  output.height = outH;
  const ctx = output.getContext('2d');
  ctx.fillStyle = '#ffffff';
  ctx.fillRect(0, 0, outW, outH);
  ctx.imageSmoothingEnabled = true;
  ctx.imageSmoothingQuality = 'high';
  ctx.drawImage(
    rotatedSourceCanvas,
    pixelCrop.x,
    pixelCrop.y,
    pixelCrop.width,
    pixelCrop.height,
    0,
    0,
    outW,
    outH
  );
  return output;
}

async function createRotatedSourceCanvas(imageSrc, rotation = 0) {
  const image = await loadImageElement(imageSrc);
  const canvas = document.createElement('canvas');
  const ctx = canvas.getContext('2d');

  const rotRad = getRadianAngle(rotation);
  const { width: bBoxWidth, height: bBoxHeight } = rotateSize(image.width, image.height, rotation);

  canvas.width = Math.max(1, Math.round(bBoxWidth));
  canvas.height = Math.max(1, Math.round(bBoxHeight));

  ctx.translate(canvas.width / 2, canvas.height / 2);
  ctx.rotate(rotRad);
  ctx.translate(-image.width / 2, -image.height / 2);
  ctx.drawImage(image, 0, 0);
  return { canvas, naturalWidth: image.width, naturalHeight: image.height };
}

export async function createCompressedBannerFiles(imageSrc, pixelCrop = null, rotation = 0) {
  const { canvas } = await createRotatedSourceCanvas(imageSrc, rotation);

  let crop = pixelCrop;
  if (!crop) {
    const aspect = 3;
    const srcAspect = canvas.width / canvas.height;
    let w = canvas.width;
    let h = canvas.height;
    let x = 0;
    let y = 0;
    if (srcAspect > aspect) {
      w = Math.round(canvas.height * aspect);
      x = Math.round((canvas.width - w) / 2);
    } else if (srcAspect < aspect) {
      h = Math.round(canvas.width / aspect);
      y = Math.round((canvas.height - h) / 2);
    }
    crop = { x, y, width: w, height: h };
  }

  const fullCanvas = renderCroppedCanvas(canvas, crop, 1200, 400);
  const thumbCanvas = renderCroppedCanvas(canvas, crop, 480, 160);

  const [fullFile, thumbFile] = await Promise.all([
    encodeWithinBudget(fullCanvas, 'banner-full', 0.8, 150 * 1024),
    encodeWithinBudget(thumbCanvas, 'banner-thumb', 0.78, 50 * 1024),
  ]);

  return { fullFile, thumbFile };
}

export async function createCompressedAvatarFiles(imageSrc, pixelCrop, rotation = 0) {
  const { canvas } = await createRotatedSourceCanvas(imageSrc, rotation);
  const largeCanvas = renderCroppedCanvas(canvas, pixelCrop, 256, 256);
  const smallCanvas = renderCroppedCanvas(canvas, pixelCrop, 96, 96);

  const [largeFile, smallFile] = await Promise.all([
    encodeWithinBudget(largeCanvas, 'avatar-256', 0.84, 75 * 1024),
    encodeWithinBudget(smallCanvas, 'avatar-96', 0.82, 25 * 1024),
  ]);

  return { largeFile, smallFile };
}
