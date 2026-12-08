import { useState } from 'react';
import { Paperclip } from 'lucide-react';
import { openResourcePreview } from '../utils/openResource';

export default function TaggedResourcePills({ resources = [] }) {
  const [openingId, setOpeningId] = useState(null);
  const [error, setError] = useState('');

  if (!resources || resources.length === 0) return null;

  async function handleOpen(res) {
    try {
      setError('');
      setOpeningId(res.id);
      await openResourcePreview(res.id);
    } catch (err) {
      setError(err.message || 'Unable to open resource');
    } finally {
      setOpeningId(null);
    }
  }

  return (
    <div className="tagged-pills-wrap">
      <div className="tagged-pills">
        {resources.map((res) => (
          <button
            key={res.id}
            type="button"
            className="resource-chip is-clickable"
            onClick={() => handleOpen(res)}
            disabled={openingId === res.id}
            title={`Open ${res.title}`}
          >
            <Paperclip size={14} strokeWidth={2.1} className="resource-chip-icon" aria-hidden="true" />
            <span className="resource-chip-label">{res.title}</span>
          </button>
        ))}
      </div>
      {error && <small className="tagged-pill-error">{error}</small>}
    </div>
  );
}
