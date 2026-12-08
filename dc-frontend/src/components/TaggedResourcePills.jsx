import { useState } from 'react';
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
            className="tagged-pill"
            onClick={() => handleOpen(res)}
            disabled={openingId === res.id}
            title={`Open ${res.title}`}
          >
            <span>📎</span>
            <span>/{res.title}</span>
          </button>
        ))}
      </div>
      {error && <small className="tagged-pill-error">{error}</small>}
    </div>
  );
}
