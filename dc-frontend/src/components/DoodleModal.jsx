import { useEffect, useRef, useState } from 'react';
import { Eraser, Highlighter, Pen, Redo2, RotateCcw, Trash2, Undo2, X } from 'lucide-react';

const CANVAS_W = 800;
const CANVAS_H = 460;

const COLORS = [
  '#0f172a',
  '#2563eb',
  '#059669',
  '#dc2626',
  '#7c3aed',
  '#d97706',
  '#0284c7',
];

function drawStroke(ctx, stroke) {
  if (!stroke || !Array.isArray(stroke.points) || stroke.points.length === 0) return;
  ctx.save();
  ctx.lineCap = 'round';
  ctx.lineJoin = 'round';
  ctx.lineWidth = stroke.width || 4;

  if (stroke.tool === 'eraser') {
    ctx.strokeStyle = '#ffffff';
    ctx.globalAlpha = 1;
  } else if (stroke.tool === 'highlighter') {
    ctx.strokeStyle = stroke.color || '#facc15';
    ctx.globalAlpha = 0.35;
  } else {
    ctx.strokeStyle = stroke.color || '#0f172a';
    ctx.globalAlpha = 1;
  }

  ctx.beginPath();
  const pts = stroke.points;
  ctx.moveTo(pts[0].x, pts[0].y);
  if (pts.length === 1) {
    ctx.lineTo(pts[0].x + 0.01, pts[0].y + 0.01);
  } else {
    for (let i = 1; i < pts.length; i += 1) {
      ctx.lineTo(pts[i].x, pts[i].y);
    }
  }
  ctx.stroke();
  ctx.restore();
}

function renderStrokesToCanvas(canvas, strokes) {
  if (!canvas) return;
  const ctx = canvas.getContext('2d');
  if (!ctx) return;
  ctx.save();
  ctx.setTransform(1, 0, 0, 1, 0, 0);
  ctx.fillStyle = '#ffffff';
  ctx.fillRect(0, 0, canvas.width, canvas.height);
  const scaleX = canvas.width / CANVAS_W;
  const scaleY = canvas.height / CANVAS_H;
  ctx.scale(scaleX, scaleY);
  for (const stroke of strokes) {
    drawStroke(ctx, stroke);
  }
  ctx.restore();
}

export default function DoodleModal({ open, initialStrokes = null, onClose, onSave }) {
  const canvasRef = useRef(null);
  const drawingRef = useRef(false);
  const activeStrokeRef = useRef(null);

  const [tool, setTool] = useState('pen');
  const [color, setColor] = useState('#0f172a');
  const [thickness, setThickness] = useState(4);
  const [strokes, setStrokes] = useState([]);
  const [redoStack, setRedoStack] = useState([]);

  useEffect(() => {
    if (!open) return;
    let parsed = [];
    if (Array.isArray(initialStrokes)) {
      parsed = initialStrokes;
    } else if (typeof initialStrokes === 'string' && initialStrokes.trim()) {
      try {
        const arr = JSON.parse(initialStrokes);
        if (Array.isArray(arr)) parsed = arr;
      } catch {
        parsed = [];
      }
    }
    setStrokes(parsed);
    setRedoStack([]);
  }, [open, initialStrokes]);

  useEffect(() => {
    if (!open) return;
    renderStrokesToCanvas(canvasRef.current, strokes);
  }, [open, strokes]);

  if (!open) return null;

  function toVirtualPoint(e) {
    const canvas = canvasRef.current;
    const rect = canvas.getBoundingClientRect();
    const x = ((e.clientX - rect.left) / Math.max(1, rect.width)) * CANVAS_W;
    const y = ((e.clientY - rect.top) / Math.max(1, rect.height)) * CANVAS_H;
    return {
      x: Math.max(0, Math.min(CANVAS_W, Math.round(x * 10) / 10)),
      y: Math.max(0, Math.min(CANVAS_H, Math.round(y * 10) / 10)),
    };
  }

  function handlePointerDown(e) {
    if (e.button !== undefined && e.button !== 0 && e.pointerType === 'mouse') return;
    e.preventDefault();
    e.currentTarget.setPointerCapture?.(e.pointerId);
    const pt = toVirtualPoint(e);
    const width =
      tool === 'highlighter' ? Math.max(10, thickness * 2.5) : tool === 'eraser' ? Math.max(12, thickness * 2.5) : thickness;
    const stroke = {
      tool,
      color: tool === 'highlighter' && color === '#0f172a' ? '#facc15' : color,
      width,
      points: [pt],
    };
    drawingRef.current = true;
    activeStrokeRef.current = stroke;
    renderStrokesToCanvas(canvasRef.current, [...strokes, stroke]);
  }

  function handlePointerMove(e) {
    if (!drawingRef.current || !activeStrokeRef.current) return;
    e.preventDefault();
    const pt = toVirtualPoint(e);
    activeStrokeRef.current.points.push(pt);
    renderStrokesToCanvas(canvasRef.current, [...strokes, activeStrokeRef.current]);
  }

  function handlePointerUp(e) {
    if (!drawingRef.current || !activeStrokeRef.current) return;
    e.preventDefault();
    drawingRef.current = false;
    const finished = activeStrokeRef.current;
    activeStrokeRef.current = null;
    setStrokes((prev) => [...prev, finished]);
    setRedoStack([]);
  }

  function handleUndo() {
    if (strokes.length === 0) return;
    const last = strokes[strokes.length - 1];
    setStrokes((prev) => prev.slice(0, -1));
    setRedoStack((prev) => [...prev, last]);
  }

  function handleRedo() {
    if (redoStack.length === 0) return;
    const restored = redoStack[redoStack.length - 1];
    setRedoStack((prev) => prev.slice(0, -1));
    setStrokes((prev) => [...prev, restored]);
  }

  function handleClear() {
    if (strokes.length === 0) return;
    setRedoStack([]);
    setStrokes([]);
  }

  function handleSave() {
    const canvas = canvasRef.current;
    renderStrokesToCanvas(canvas, strokes);
    const dataUrl = canvas.toDataURL('image/png');
    onSave({
      dataUrl,
      strokesJson: JSON.stringify(strokes),
    });
  }

  return (
    <div className="dc-modal-backdrop" onClick={onClose}>
      <div
        className="dc-card dc-modal-card doodle-modal-card"
        onClick={(e) => e.stopPropagation()}
        role="dialog"
        aria-modal="true"
        aria-label="Doodle canvas"
      >
        <div className="doodle-modal-head">
          <div>
            <h3>Doodle Canvas</h3>
            <p>Draw with mouse, touch, or stylus. Saved strokes stay editable later.</p>
          </div>
          <button
            type="button"
            className="dc-btn-outline"
            onClick={onClose}
            aria-label="Close doodle modal"
          >
            <X size={18} />
          </button>
        </div>

        <div className="doodle-toolbar">
          <div className="doodle-tool-group">
            <button
              type="button"
              className={`doodle-tool-btn ${tool === 'pen' ? 'active' : ''}`}
              onClick={() => setTool('pen')}
              title="Pen"
            >
              <Pen size={16} />
              <span>Pen</span>
            </button>
            <button
              type="button"
              className={`doodle-tool-btn ${tool === 'highlighter' ? 'active' : ''}`}
              onClick={() => setTool('highlighter')}
              title="Highlighter"
            >
              <Highlighter size={16} />
              <span>Highlighter</span>
            </button>
            <button
              type="button"
              className={`doodle-tool-btn ${tool === 'eraser' ? 'active' : ''}`}
              onClick={() => setTool('eraser')}
              title="Eraser"
            >
              <Eraser size={16} />
              <span>Eraser</span>
            </button>
          </div>

          <div className="doodle-tool-group">
            {COLORS.map((c) => (
              <button
                key={c}
                type="button"
                className={`doodle-color-dot ${color === c ? 'active' : ''}`}
                style={{ backgroundColor: c }}
                onClick={() => setColor(c)}
                aria-label={`Color ${c}`}
              />
            ))}
            <input
              type="color"
              value={color}
              onChange={(e) => setColor(e.target.value)}
              className="doodle-color-input"
              aria-label="Custom color"
            />
          </div>

          <label className="doodle-size-wrap">
            <span>Size {thickness}px</span>
            <input
              type="range"
              min={1}
              max={20}
              value={thickness}
              onChange={(e) => setThickness(Number(e.target.value))}
            />
          </label>

          <div className="doodle-tool-group">
            <button
              type="button"
              className="doodle-tool-btn"
              onClick={handleUndo}
              disabled={strokes.length === 0}
              title="Undo"
            >
              <Undo2 size={16} />
            </button>
            <button
              type="button"
              className="doodle-tool-btn"
              onClick={handleRedo}
              disabled={redoStack.length === 0}
              title="Redo"
            >
              <Redo2 size={16} />
            </button>
            <button
              type="button"
              className="doodle-tool-btn"
              onClick={handleClear}
              disabled={strokes.length === 0}
              title="Clear canvas"
            >
              <Trash2 size={16} />
            </button>
          </div>
        </div>

        <div className="doodle-canvas-wrap">
          <canvas
            ref={canvasRef}
            width={CANVAS_W * 2}
            height={CANVAS_H * 2}
            className="doodle-canvas"
            onPointerDown={handlePointerDown}
            onPointerMove={handlePointerMove}
            onPointerUp={handlePointerUp}
            onPointerCancel={handlePointerUp}
          />
        </div>

        <div className="doodle-modal-foot">
          <button type="button" className="dc-btn-outline" onClick={handleClear} disabled={strokes.length === 0}>
            <RotateCcw size={15} />
            Reset
          </button>
          <div style={{ display: 'flex', gap: 10 }}>
            <button type="button" className="dc-btn-outline" onClick={onClose}>
              Cancel
            </button>
            <button type="button" className="dc-btn-primary" onClick={handleSave}>
              Save to Note
            </button>
          </div>
        </div>
      </div>
    </div>
  );
}
