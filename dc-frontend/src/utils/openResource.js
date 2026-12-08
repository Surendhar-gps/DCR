import { resolveResourceUrl } from '../services/api';

const LOADING_PAGE =
  '<!doctype html><title>Loading preview</title>' +
  '<body style="margin:0;display:grid;place-items:center;height:100vh;' +
  'font-family:system-ui,sans-serif;color:#555;background:#f6f7ff">' +
  'Loading preview...</body>';

export async function openResourcePreview(resourceId, page = null) {
  const previewWindow = window.open('about:blank', '_blank');
  if (!previewWindow) {
    throw new Error('Please allow pop-ups to preview resources.');
  }

  previewWindow.document.write(LOADING_PAGE);
  previewWindow.document.close();

  try {
    const target = await resolveResourceUrl(resourceId, 'preview');
    const pageNum = Number(page);
    const hasHash = target.url.includes('#');
    const finalUrl =
      Number.isFinite(pageNum) && pageNum > 0 && !hasHash
        ? `${target.url}#page=${pageNum}`
        : target.url;
    previewWindow.location.href = finalUrl;
    if (target.revoke) {
      window.setTimeout(target.revoke, 5 * 60 * 1000);
    }
  } catch (err) {
    previewWindow.close();
    throw err;
  }
}
