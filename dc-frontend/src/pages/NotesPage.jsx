import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import DOMPurify from 'dompurify';
import Modal from '../components/Modal';
import { jsPDF } from 'jspdf';
import { EditorContent, NodeViewWrapper, ReactNodeViewRenderer, useEditor } from '@tiptap/react';
import StarterKit from '@tiptap/starter-kit';
import Underline from '@tiptap/extension-underline';
import Highlight from '@tiptap/extension-highlight';
import { TextStyle } from '@tiptap/extension-text-style';
import Color from '@tiptap/extension-color';
import TextAlign from '@tiptap/extension-text-align';
import Link from '@tiptap/extension-link';
import TaskList from '@tiptap/extension-task-list';
import TaskItem from '@tiptap/extension-task-item';
import TiptapImage from '@tiptap/extension-image';
import {
  AlignCenter,
  AlignLeft,
  AlignRight,
  ArrowDown,
  ArrowLeft,
  ArrowUp,
  BellPlus,
  Bold,
  CheckSquare,
  Code,
  Code2,
  Download,
  FileText,
  Heading1,
  Heading2,
  Heading3,
  Highlighter,
  ImagePlus,
  Italic,
  Link2,
  List,
  ListOrdered,
  Minus,
  Paintbrush,
  Pencil,
  Pin,
  Plus,
  Quote,
  Redo2,
  RemoveFormatting,
  RotateCcw,
  Search,
  Strikethrough,
  Trash2,
  Underline as UnderlineIcon,
  Undo2,
} from 'lucide-react';
import {
  createNote,
  createReminder,
  deleteNotePermanently,
  fetchAuthorizedNoteImageUrl,
  listNotes,
  restoreNote,
  trashNote,
  updateNote,
  uploadNoteImage,
} from '../services/api';
import { useToast } from '../context/ToastContext';
import { emitDataUpdate } from '../hooks/useAutoRefresh';
import DoodleModal from '../components/DoodleModal';
import ResourceSlashInput from '../components/ResourceSlashInput';
import TaggedResourcePills from '../components/TaggedResourcePills';
import '../styles/NewModules.css';
import '../styles/NotesPage.css';

const LABEL_OPTIONS = [
  { id: 'default', name: 'Default', hex: '#94a3b8' },
  { id: 'blue', name: 'Blue', hex: '#3b82f6' },
  { id: 'green', name: 'Green', hex: '#10b981' },
  { id: 'amber', name: 'Amber', hex: '#f59e0b' },
  { id: 'rose', name: 'Rose', hex: '#f43f5e' },
  { id: 'purple', name: 'Purple', hex: '#8b5cf6' },
];

const SANITIZE_CFG = {
  ADD_TAGS: ['mark'],
  ADD_ATTR: ['data-doodle-strokes', 'data-type', 'data-checked', 'data-color', 'target', 'rel', 'style'],
};

function sanitizeHtml(html) {
  return DOMPurify.sanitize(html || '', SANITIZE_CFG);
}

function stripHtmlToText(html) {
  if (!html) return '';
  const div = document.createElement('div');
  div.innerHTML = sanitizeHtml(html);
  return (div.textContent || div.innerText || '').trim();
}

function formatShortTime(value) {
  if (!value) return '—';
  const s = String(value).trim();
  const hasOffset = /[zZ]$|[+-]\d{2}:?\d{2}$/.test(s);
  const d = new Date(hasOffset ? s : `${s}Z`);
  if (Number.isNaN(d.getTime())) return '—';
  return d.toLocaleString('en-IN', {
    day: '2-digit',
    month: 'short',
    hour: '2-digit',
    minute: '2-digit',
  });
}

function NoteImageComponent({ node, editor, getPos, deleteNode, updateAttributes }) {
  const { src, alt, doodleStrokes } = node.attrs;
  const [resolvedUrl, setResolvedUrl] = useState(() =>
    src && (src.startsWith('data:') || src.startsWith('blob:')) ? src : ''
  );
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    let active = true;
    let createdBlob = null;
    if (!src) return undefined;
    if (src.startsWith('data:') || src.startsWith('blob:')) {
      setResolvedUrl(src);
      setFailed(false);
      return undefined;
    }
    fetchAuthorizedNoteImageUrl(src)
      .then((blobUrl) => {
        if (!active) {
          if (blobUrl.startsWith('blob:')) URL.revokeObjectURL(blobUrl);
          return;
        }
        createdBlob = blobUrl;
        setResolvedUrl(blobUrl);
        setFailed(false);
      })
      .catch(() => {
        if (active) setFailed(true);
      });
    return () => {
      active = false;
      if (createdBlob && createdBlob.startsWith('blob:')) {
        URL.revokeObjectURL(createdBlob);
      }
    };
  }, [src]);

  function moveBlock(direction) {
    if (typeof getPos !== 'function') return;
    const pos = getPos();
    const { state, view } = editor;
    const $pos = state.doc.resolve(pos);
    const index = $pos.index($pos.depth);
    const parent = $pos.parent;
    const tr = state.tr;

    if (direction === -1 && index > 0) {
      const prevNode = parent.child(index - 1);
      const from = pos - prevNode.nodeSize;
      tr.delete(pos, pos + node.nodeSize);
      tr.insert(from, node);
      view.dispatch(tr);
    } else if (direction === 1 && index < parent.childCount - 1) {
      const nextNode = parent.child(index + 1);
      const insertAfter = pos + nextNode.nodeSize;
      tr.delete(pos, pos + node.nodeSize);
      tr.insert(insertAfter, node);
      view.dispatch(tr);
    }
  }

  function handleEditDoodle() {
    if (!doodleStrokes) return;
    window.dispatchEvent(
      new CustomEvent('doffice:edit-doodle', {
        detail: {
          strokesJson: doodleStrokes,
          onApply: ({ dataUrl, strokesJson }) => {
            updateAttributes({ src: dataUrl, doodleStrokes: strokesJson });
          },
        },
      })
    );
  }

  return (
    <NodeViewWrapper className="note-image-node" data-drag-handle="">
      {failed ? (
        <div style={{ padding: 16, fontSize: 13, color: '#dc2626' }}>Image unavailable</div>
      ) : resolvedUrl ? (
        <img src={resolvedUrl} alt={alt || (doodleStrokes ? 'Doodle' : 'Note image')} />
      ) : (
        <div style={{ padding: 16, fontSize: 13, color: '#64748b' }}>Loading image...</div>
      )}
      <div className="note-image-actions" contentEditable={false}>
        {doodleStrokes && (
          <button type="button" onClick={handleEditDoodle} title="Edit doodle strokes">
            <Pencil size={13} />
            Edit Doodle
          </button>
        )}
        <button type="button" onClick={() => moveBlock(-1)} title="Move block up">
          <ArrowUp size={13} />
        </button>
        <button type="button" onClick={() => moveBlock(1)} title="Move block down">
          <ArrowDown size={13} />
        </button>
        <button type="button" className="danger" onClick={deleteNode} title="Remove from note">
          <Trash2 size={13} />
          Remove
        </button>
      </div>
    </NodeViewWrapper>
  );
}

const DoodleImage = TiptapImage.extend({
  draggable: true,
  addAttributes() {
    return {
      ...this.parent?.(),
      doodleStrokes: {
        default: null,
        parseHTML: (el) => el.getAttribute('data-doodle-strokes'),
        renderHTML: (attrs) =>
          attrs.doodleStrokes ? { 'data-doodle-strokes': attrs.doodleStrokes } : {},
      },
    };
  },
  addNodeView() {
    return ReactNodeViewRenderer(NoteImageComponent);
  },
});

export default function NotesPage() {
  const toast = useToast();
  const [notes, setNotes] = useState([]);
  const [viewMode, setViewMode] = useState('active'); // active | trash
  const [selectedId, setSelectedId] = useState(null);
  const [mobileEditorOpen, setMobileEditorOpen] = useState(false);

  const [search, setSearch] = useState('');
  const [colorFilter, setColorFilter] = useState('all');
  const [sortBy, setSortBy] = useState('recent');

  const [draftTitle, setDraftTitle] = useState('');
  const [draftHtml, setDraftHtml] = useState('');
  const [draftColor, setDraftColor] = useState('default');
  const [draftPinned, setDraftPinned] = useState(false);
  const [draftTagged, setDraftTagged] = useState([]);
  const [slashText, setSlashText] = useState('');

  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [saveStatus, setSaveStatus] = useState('Saved');
  const [lastUndoTrash, setLastUndoTrash] = useState(null);

  const [doodleOpen, setDoodleOpen] = useState(false);
  const [doodleInitialStrokes, setDoodleInitialStrokes] = useState(null);
  const doodleApplyRef = useRef(null);

  const [remindModalOpen, setRemindModalOpen] = useState(false);
  const [remindWhen, setRemindWhen] = useState('');
  const [remindSaving, setRemindSaving] = useState(false);

  const imageInputRef = useRef(null);
  const suppressUpdateRef = useRef(false);
  const saveTimerRef = useRef(null);
  const activeIdRef = useRef(null);

  const selectedNote = useMemo(
    () => notes.find((n) => n.id === selectedId) || null,
    [notes, selectedId]
  );

  const editor = useEditor({
    extensions: [
      StarterKit.configure({
        link: false,
        underline: false,
      }),
      Underline,
      TextStyle,
      Color,
      Highlight.configure({ multicolor: true }),
      TextAlign.configure({ types: ['heading', 'paragraph'] }),
      Link.configure({
        openOnClick: false,
        autolink: true,
        HTMLAttributes: { target: '_blank', rel: 'noopener noreferrer' },
      }),
      TaskList,
      TaskItem.configure({ nested: true }),
      DoodleImage.configure({ allowBase64: true }),
    ],
    content: '',
    onUpdate: ({ editor: ed }) => {
      if (suppressUpdateRef.current) return;
      const html = sanitizeHtml(ed.getHTML());
      setDraftHtml(html);
      setSaveStatus('Saving...');
    },
  });

  useEffect(() => {
    function onEditDoodleEvent(e) {
      const { strokesJson, onApply } = e.detail || {};
      doodleApplyRef.current = onApply || null;
      setDoodleInitialStrokes(strokesJson || null);
      setDoodleOpen(true);
    }
    window.addEventListener('doffice:edit-doodle', onEditDoodleEvent);
    return () => window.removeEventListener('doffice:edit-doodle', onEditDoodleEvent);
  }, []);

  const loadNotes = useCallback(async (mode = viewMode) => {
    try {
      setLoading(true);
      setError('');
      const data = await listNotes(mode === 'trash');
      const list = Array.isArray(data) ? data : [];
      setNotes(list);
      setSelectedId((prev) => {
        if (prev && list.some((n) => n.id === prev)) return prev;
        return list[0]?.id ?? null;
      });
    } catch (err) {
      setError(err.message || 'Unable to load notes.');
    } finally {
      setLoading(false);
    }
  }, [viewMode]);

  useEffect(() => {
    loadNotes(viewMode);
  }, [viewMode, loadNotes]);

  useEffect(() => {
    if (!selectedNote) {
      activeIdRef.current = null;
      if (editor) {
        suppressUpdateRef.current = true;
        editor.commands.setContent('');
        suppressUpdateRef.current = false;
      }
      setDraftTitle('');
      setDraftHtml('');
      setDraftColor('default');
      setDraftPinned(false);
      setDraftTagged([]);
      return;
    }

    if (activeIdRef.current !== selectedNote.id) {
      activeIdRef.current = selectedNote.id;
      const cleanHtml = sanitizeHtml(selectedNote.contentHtml || '');
      setDraftTitle(selectedNote.title || 'Untitled note');
      setDraftHtml(cleanHtml);
      setDraftColor(selectedNote.colorLabel || 'default');
      setDraftPinned(Boolean(selectedNote.pinned));
      setDraftTagged(Array.isArray(selectedNote.taggedResources) ? selectedNote.taggedResources : []);
      setSaveStatus('Saved');
      if (editor) {
        suppressUpdateRef.current = true;
        editor.commands.setContent(cleanHtml || '<p></p>');
        suppressUpdateRef.current = false;
      }
    }
  }, [selectedNote, editor]);

  // Debounced autosave
  useEffect(() => {
    if (!selectedNote || viewMode === 'trash') return undefined;
    if (activeIdRef.current !== selectedNote.id) return undefined;

    const currentTagIds = draftTagged.map((r) => r.id).join(',');
    const serverTagIds = (selectedNote.taggedResources || []).map((r) => r.id).join(',');
    const changed =
      draftTitle !== selectedNote.title ||
      draftHtml !== sanitizeHtml(selectedNote.contentHtml || '') ||
      draftColor !== (selectedNote.colorLabel || 'default') ||
      draftPinned !== Boolean(selectedNote.pinned) ||
      currentTagIds !== serverTagIds;

    if (!changed) return undefined;

    setSaveStatus('Saving...');
    if (saveTimerRef.current) window.clearTimeout(saveTimerRef.current);

    const noteId = selectedNote.id;
    const payload = {
      title: draftTitle,
      contentHtml: sanitizeHtml(draftHtml),
      colorLabel: draftColor,
      pinned: draftPinned,
      taggedResourceIds: draftTagged.map((r) => r.id),
    };

    saveTimerRef.current = window.setTimeout(async () => {
      try {
        const updated = await updateNote(noteId, payload);
        setNotes((prev) => prev.map((n) => (n.id === updated.id ? updated : n)));
        setSaveStatus(`Saved · ${new Date().toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })}`);
      } catch (err) {
        setSaveStatus('Save failed');
        toast.error(err.message || 'Could not autosave note.');
      }
    }, 650);

    return () => {
      if (saveTimerRef.current) window.clearTimeout(saveTimerRef.current);
    };
  }, [draftTitle, draftHtml, draftColor, draftPinned, draftTagged, selectedNote, viewMode, toast]);

  const filteredNotes = useMemo(() => {
    const q = search.trim().toLowerCase();
    const list = notes.filter((n) => {
      if (colorFilter !== 'all' && (n.colorLabel || 'default') !== colorFilter) {
        return false;
      }
      if (!q) return true;
      const text = stripHtmlToText(n.contentHtml).toLowerCase();
      return (n.title || '').toLowerCase().includes(q) || text.includes(q);
    });
    return [...list].sort((a, b) => {
      if (a.pinned !== b.pinned) return a.pinned ? -1 : 1;
      if (sortBy === 'title') {
        return (a.title || '').localeCompare(b.title || '');
      }
      if (sortBy === 'created') {
        return new Date(b.createdAt) - new Date(a.createdAt);
      }
      return new Date(b.updatedAt) - new Date(a.updatedAt);
    });
  }, [notes, search, colorFilter, sortBy]);

  async function handleCreateNote() {
    try {
      setViewMode('active');
      const created = await createNote({
        title: 'Untitled note',
        contentHtml: '<p></p>',
        colorLabel: 'default',
        pinned: false,
      });
      setNotes((prev) => [created, ...prev]);
      setSelectedId(created.id);
      setMobileEditorOpen(true);
      toast.success('New note created.');
    } catch (err) {
      toast.error(err.message || 'Could not create note.');
    }
  }

  async function handleMoveToTrash(note) {
    if (!note) return;
    if (!window.confirm(`Move "${note.title}" to Trash?`)) return;
    try {
      await trashNote(note.id);
      setNotes((prev) => prev.filter((n) => n.id !== note.id));
      if (selectedId === note.id) {
        setSelectedId(null);
        setMobileEditorOpen(false);
      }
      setLastUndoTrash({ id: note.id, title: note.title });
      toast.success('Note moved to Trash.');
    } catch (err) {
      toast.error(err.message || 'Could not trash note.');
    }
  }

  async function handleUndoTrash() {
    if (!lastUndoTrash) return;
    try {
      const restored = await restoreNote(lastUndoTrash.id);
      setLastUndoTrash(null);
      if (viewMode === 'active') {
        setNotes((prev) => [restored, ...prev]);
        setSelectedId(restored.id);
      } else {
        loadNotes(viewMode);
      }
      toast.success('Note restored.');
    } catch (err) {
      toast.error(err.message || 'Could not restore note.');
    }
  }

  async function handleRestore(note) {
    try {
      await restoreNote(note.id);
      setNotes((prev) => prev.filter((n) => n.id !== note.id));
      if (selectedId === note.id) {
        setSelectedId(null);
        setMobileEditorOpen(false);
      }
      toast.success('Note restored to active notes.');
    } catch (err) {
      toast.error(err.message || 'Could not restore note.');
    }
  }

  async function handleDeletePermanent(note) {
    if (!window.confirm(`Delete "${note.title}" permanently? This cannot be undone.`)) return;
    try {
      await deleteNotePermanently(note.id);
      setNotes((prev) => prev.filter((n) => n.id !== note.id));
      if (selectedId === note.id) {
        setSelectedId(null);
        setMobileEditorOpen(false);
      }
      toast.success('Note deleted permanently.');
    } catch (err) {
      toast.error(err.message || 'Could not delete note.');
    }
  }

  async function handleImagePick(e) {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file || !editor) return;
    if (file.size > 5 * 1024 * 1024) {
      toast.error('Please choose an image smaller than 5 MB.');
      return;
    }
    try {
      const uploaded = await uploadNoteImage(file);
      editor.chain().focus().setImage({ src: uploaded.url, alt: file.name }).run();
      toast.success('Image inserted.');
    } catch (err) {
      toast.error(err.message || 'Image upload failed.');
    }
  }

  function handleSaveDoodle({ dataUrl, strokesJson }) {
    if (typeof doodleApplyRef.current === 'function') {
      doodleApplyRef.current({ dataUrl, strokesJson });
    } else if (editor) {
      editor
        .chain()
        .focus()
        .insertContent({
          type: 'image',
          attrs: { src: dataUrl, alt: 'Doodle', doodleStrokes: strokesJson },
        })
        .run();
    }
    doodleApplyRef.current = null;
    setDoodleInitialStrokes(null);
    setDoodleOpen(false);
  }

  function handleSetLink() {
    if (!editor) return;
    const prev = editor.getAttributes('link').href || '';
    const url = window.prompt('Enter URL (https://...)', prev);
    if (url === null) return;
    if (!url.trim()) {
      editor.chain().focus().extendMarkRange('link').unsetLink().run();
      return;
    }
    editor.chain().focus().extendMarkRange('link').setLink({ href: url.trim() }).run();
  }

  function handleExportTxt() {
    if (!selectedNote) return;
    const body = editor ? editor.getText() : stripHtmlToText(draftHtml);
    const content = `${draftTitle}\n${'='.repeat(Math.max(4, draftTitle.length))}\n\n${body}\n`;
    const blob = new Blob([content], { type: 'text/plain;charset=utf-8' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `${(draftTitle || 'note').replace(/[^a-z0-9_-]+/gi, '_')}.txt`;
    a.click();
    URL.revokeObjectURL(url);
  }

  function handleExportPdf() {
    if (!selectedNote) return;
    const doc = new jsPDF({ unit: 'pt', format: 'a4' });
    const pageW = doc.internal.pageSize.getWidth();
    const margin = 44;
    let y = 52;

    doc.setFontSize(18);
    doc.text(draftTitle || 'Untitled note', margin, y);
    y += 24;

    doc.setFontSize(10);
    doc.setTextColor(100);
    doc.text(`Updated ${formatShortTime(selectedNote.updatedAt)}`, margin, y);
    y += 22;

    doc.setFontSize(11);
    doc.setTextColor(20);
    const text = editor ? editor.getText() : stripHtmlToText(draftHtml);
    const lines = doc.splitTextToSize(text || '(Empty note)', pageW - margin * 2);
    for (const line of lines) {
      if (y > 760) {
        doc.addPage();
        y = 52;
      }
      doc.text(line, margin, y);
      y += 16;
    }

    const imgEls = document.querySelectorAll('.notes-editor-scroll .tiptap img');
    for (const imgEl of imgEls) {
      try {
        const canvas = document.createElement('canvas');
        const w = imgEl.naturalWidth || 400;
        const h = imgEl.naturalHeight || 240;
        canvas.width = w;
        canvas.height = h;
        const ctx = canvas.getContext('2d');
        ctx.fillStyle = '#ffffff';
        ctx.fillRect(0, 0, w, h);
        ctx.drawImage(imgEl, 0, 0, w, h);
        const pngData = canvas.toDataURL('image/png');
        const maxW = pageW - margin * 2;
        const ratio = Math.min(1, maxW / w);
        const drawW = w * ratio;
        const drawH = Math.min(260, h * ratio);
        if (y + drawH > 770) {
          doc.addPage();
          y = 52;
        }
        y += 10;
        doc.addImage(pngData, 'PNG', margin, y, drawW, drawH);
        y += drawH + 14;
      } catch {
        // Skip tainted/unloaded images gracefully
      }
    }

    doc.save(`${(draftTitle || 'note').replace(/[^a-z0-9_-]+/gi, '_')}.pdf`);
  }

  async function handleCreateNoteReminder(e) {
    e.preventDefault();
    if (!remindWhen) {
      toast.error('Please pick a date and time.');
      return;
    }
    try {
      setRemindSaving(true);
      const excerpt = stripHtmlToText(draftHtml).slice(0, 400);
      await createReminder({
        title: `Review note: ${draftTitle || 'Untitled note'}`,
        notes: excerpt,
        remindAt: remindWhen,
        repeatCount: 1,
        intervalMinutes: 15,
        taggedResourceIds: draftTagged.map((r) => r.id),
      });
      emitDataUpdate(['reminders', 'notifications']);
      setRemindModalOpen(false);
      setRemindWhen('');
      toast.success('Reminder scheduled from this note.');
    } catch (err) {
      toast.error(err.message || 'Could not schedule reminder.');
    } finally {
      setRemindSaving(false);
    }
  }

  return (
    <main className="dc-page">
      {lastUndoTrash && (
        <div className="notes-undo-banner">
          <span>Moved &ldquo;{lastUndoTrash.title}&rdquo; to Trash.</span>
          <div style={{ display: 'flex', gap: 8 }}>
            <button type="button" className="dc-btn-chip" onClick={handleUndoTrash}>
              <RotateCcw size={13} />
              Undo
            </button>
            <button type="button" className="dc-btn-chip" onClick={() => setLastUndoTrash(null)}>
              Dismiss
            </button>
          </div>
        </div>
      )}

      {error && <div className="dc-error" style={{ marginBottom: 14 }}>{error}</div>}

      <div className={`notes-shell ${mobileEditorOpen && selectedNote ? 'has-active' : ''}`}>
        <aside className="notes-sidebar">
          <div className="notes-sidebar-head">
            <h1>Notes</h1>
            <button type="button" className="dc-btn-primary" onClick={handleCreateNote}>
              <Plus size={16} />
              New note
            </button>
          </div>

          <div className="notes-search-wrap">
            <Search size={15} />
            <input
              className="dc-input notes-search-input"
              placeholder="Search notes..."
              value={search}
              onChange={(e) => setSearch(e.target.value)}
            />
          </div>

          <div className="notes-tabs-row">
            <button
              type="button"
              className={`notes-tab-btn ${viewMode === 'active' ? 'active' : ''}`}
              onClick={() => {
                setViewMode('active');
                setMobileEditorOpen(false);
              }}
            >
              Notes
            </button>
            <button
              type="button"
              className={`notes-tab-btn ${viewMode === 'trash' ? 'active' : ''}`}
              onClick={() => {
                setViewMode('trash');
                setMobileEditorOpen(false);
              }}
            >
              Trash
            </button>
          </div>

          <div className="notes-filter-row">
            <div className="notes-color-dots" role="group" aria-label="Filter by color">
              <button
                type="button"
                className={`notes-label-dot ${colorFilter === 'all' ? 'active' : ''}`}
                style={{ background: 'linear-gradient(135deg,#3b82f6,#10b981,#f59e0b)' }}
                title="All colors"
                onClick={() => setColorFilter('all')}
              />
              {LABEL_OPTIONS.map((lbl) => (
                <button
                  key={lbl.id}
                  type="button"
                  className={`notes-label-dot ${colorFilter === lbl.id ? 'active' : ''}`}
                  style={{ backgroundColor: lbl.hex }}
                  title={lbl.name}
                  onClick={() => setColorFilter(lbl.id)}
                />
              ))}
            </div>

            <select
              className="dc-select notes-sort-select"
              value={sortBy}
              onChange={(e) => setSortBy(e.target.value)}
              aria-label="Sort notes"
            >
              <option value="recent">Recent</option>
              <option value="created">Created</option>
              <option value="title">Title</option>
            </select>
          </div>

          <div className="notes-list">
            {loading ? (
              <p style={{ fontSize: 13, color: 'var(--text-muted)' }}>Loading notes...</p>
            ) : filteredNotes.length === 0 ? (
              <div style={{ padding: 20, textAlign: 'center', fontSize: 13, color: 'var(--text-muted)' }}>
                {viewMode === 'trash'
                  ? 'Trash is empty.'
                  : 'No notes yet. Click "New note" to start writing or doodling.'}
              </div>
            ) : (
              filteredNotes.map((n) => (
                <button
                  type="button"
                  key={n.id}
                  className={`notes-list-item label-${n.colorLabel || 'default'} ${selectedId === n.id ? 'active' : ''}`}
                  onClick={() => {
                    setSelectedId(n.id);
                    setMobileEditorOpen(true);
                  }}
                >
                  <div className="notes-list-item-top">
                    <strong>{n.title || 'Untitled note'}</strong>
                    {n.pinned && <Pin size={13} color="var(--accent)" />}
                  </div>
                  <div className="notes-list-excerpt">
                    {stripHtmlToText(n.contentHtml) || 'Empty note'}
                  </div>
                  <div className="notes-list-meta">
                    <span>{formatShortTime(n.updatedAt)}</span>
                    {n.taggedResources?.length > 0 && (
                      <span>{n.taggedResources.length} resource</span>
                    )}
                  </div>
                </button>
              ))
            )}
          </div>
        </aside>

        <section className="notes-editor-pane">
          {!selectedNote ? (
            <div style={{ padding: 48, textAlign: 'center', color: 'var(--text-muted)', margin: 'auto' }}>
              <FileText size={36} style={{ marginBottom: 10, opacity: 0.6 }} />
              <h3 style={{ margin: '0 0 6px', color: 'var(--text-primary)' }}>
                {viewMode === 'trash' ? 'Select a trashed note' : 'Select or create a note'}
              </h3>
              <p style={{ margin: 0, fontSize: 14 }}>
                Rich formatting, checklists, doodles, device images, and &ldquo;/&rdquo; resources live here privately.
              </p>
            </div>
          ) : (
            <>
              <div className="notes-editor-header">
                <div className="notes-title-row">
                  <button
                    type="button"
                    className="dc-btn-outline notes-mobile-back"
                    onClick={() => setMobileEditorOpen(false)}
                    aria-label="Back to notes list"
                  >
                    <ArrowLeft size={16} />
                  </button>
                  <input
                    className="notes-title-input"
                    value={draftTitle}
                    onChange={(e) => setDraftTitle(e.target.value)}
                    placeholder="Note title..."
                    disabled={viewMode === 'trash'}
                  />
                </div>
                <span className="notes-save-indicator">
                  {viewMode === 'trash' ? 'In Trash' : saveStatus}
                </span>
              </div>

              <div className="notes-action-strip">
                {viewMode === 'active' ? (
                  <>
                    <button
                      type="button"
                      className={`dc-btn-chip ${draftPinned ? 'active' : ''}`}
                      onClick={() => setDraftPinned((p) => !p)}
                    >
                      <Pin size={14} />
                      {draftPinned ? 'Pinned' : 'Pin'}
                    </button>

                    <div className="notes-color-dots">
                      {LABEL_OPTIONS.map((lbl) => (
                        <button
                          key={lbl.id}
                          type="button"
                          className={`notes-label-dot ${draftColor === lbl.id ? 'active' : ''}`}
                          style={{ backgroundColor: lbl.hex }}
                          title={`Label: ${lbl.name}`}
                          onClick={() => setDraftColor(lbl.id)}
                        />
                      ))}
                    </div>

                    <button
                      type="button"
                      className="dc-btn-chip"
                      onClick={() => {
                        doodleApplyRef.current = null;
                        setDoodleInitialStrokes(null);
                        setDoodleOpen(true);
                      }}
                    >
                      <Paintbrush size={14} />
                      Doodle
                    </button>

                    <button
                      type="button"
                      className="dc-btn-chip"
                      onClick={() => imageInputRef.current?.click()}
                    >
                      <ImagePlus size={14} />
                      Image
                    </button>
                    <input
                      ref={imageInputRef}
                      type="file"
                      accept="image/png,image/jpeg,image/webp"
                      hidden
                      onChange={handleImagePick}
                    />

                    <button
                      type="button"
                      className="dc-btn-chip"
                      onClick={() => setRemindModalOpen(true)}
                    >
                      <BellPlus size={14} />
                      Remind me
                    </button>

                    <button type="button" className="dc-btn-chip" onClick={handleExportPdf}>
                      <Download size={14} />
                      PDF
                    </button>
                    <button type="button" className="dc-btn-chip" onClick={handleExportTxt}>
                      <FileText size={14} />
                      .txt
                    </button>

                    <button
                      type="button"
                      className="dc-btn-chip"
                      style={{ color: '#dc2626' }}
                      onClick={() => handleMoveToTrash(selectedNote)}
                    >
                      <Trash2 size={14} />
                      Trash
                    </button>
                  </>
                ) : (
                  <>
                    <button type="button" className="dc-btn-done" onClick={() => handleRestore(selectedNote)}>
                      <RotateCcw size={14} />
                      Restore Note
                    </button>
                    <button
                      type="button"
                      className="dc-btn-danger"
                      onClick={() => handleDeletePermanent(selectedNote)}
                    >
                      <Trash2 size={14} />
                      Delete Forever
                    </button>
                  </>
                )}
              </div>

              {viewMode === 'active' && editor && (
                <div className="notes-toolbar" role="toolbar" aria-label="Formatting toolbar">
                  <button
                    type="button"
                    className={`notes-tb-btn ${editor.isActive('bold') ? 'active' : ''}`}
                    onClick={() => editor.chain().focus().toggleBold().run()}
                    title="Bold (Ctrl+B)"
                  >
                    <Bold size={15} />
                  </button>
                  <button
                    type="button"
                    className={`notes-tb-btn ${editor.isActive('italic') ? 'active' : ''}`}
                    onClick={() => editor.chain().focus().toggleItalic().run()}
                    title="Italic (Ctrl+I)"
                  >
                    <Italic size={15} />
                  </button>
                  <button
                    type="button"
                    className={`notes-tb-btn ${editor.isActive('underline') ? 'active' : ''}`}
                    onClick={() => editor.chain().focus().toggleUnderline().run()}
                    title="Underline (Ctrl+U)"
                  >
                    <UnderlineIcon size={15} />
                  </button>
                  <button
                    type="button"
                    className={`notes-tb-btn ${editor.isActive('strike') ? 'active' : ''}`}
                    onClick={() => editor.chain().focus().toggleStrike().run()}
                    title="Strikethrough"
                  >
                    <Strikethrough size={15} />
                  </button>
                  <button
                    type="button"
                    className={`notes-tb-btn ${editor.isActive('highlight') ? 'active' : ''}`}
                    onClick={() => editor.chain().focus().toggleHighlight({ color: '#fef08a' }).run()}
                    title="Highlight"
                  >
                    <Highlighter size={15} />
                  </button>
                  <input
                    type="color"
                    className="notes-tb-color"
                    title="Text color"
                    value={editor.getAttributes('textStyle').color || '#0f172a'}
                    onChange={(e) => editor.chain().focus().setColor(e.target.value).run()}
                  />

                  <span className="notes-tb-sep" />

                  <button
                    type="button"
                    className={`notes-tb-btn ${editor.isActive('heading', { level: 1 }) ? 'active' : ''}`}
                    onClick={() => editor.chain().focus().toggleHeading({ level: 1 }).run()}
                    title="Heading 1"
                  >
                    <Heading1 size={15} />
                  </button>
                  <button
                    type="button"
                    className={`notes-tb-btn ${editor.isActive('heading', { level: 2 }) ? 'active' : ''}`}
                    onClick={() => editor.chain().focus().toggleHeading({ level: 2 }).run()}
                    title="Heading 2"
                  >
                    <Heading2 size={15} />
                  </button>
                  <button
                    type="button"
                    className={`notes-tb-btn ${editor.isActive('heading', { level: 3 }) ? 'active' : ''}`}
                    onClick={() => editor.chain().focus().toggleHeading({ level: 3 }).run()}
                    title="Heading 3"
                  >
                    <Heading3 size={15} />
                  </button>

                  <span className="notes-tb-sep" />

                  <button
                    type="button"
                    className={`notes-tb-btn ${editor.isActive('bulletList') ? 'active' : ''}`}
                    onClick={() => editor.chain().focus().toggleBulletList().run()}
                    title="Bullet list"
                  >
                    <List size={15} />
                  </button>
                  <button
                    type="button"
                    className={`notes-tb-btn ${editor.isActive('orderedList') ? 'active' : ''}`}
                    onClick={() => editor.chain().focus().toggleOrderedList().run()}
                    title="Numbered list"
                  >
                    <ListOrdered size={15} />
                  </button>
                  <button
                    type="button"
                    className={`notes-tb-btn ${editor.isActive('taskList') ? 'active' : ''}`}
                    onClick={() => editor.chain().focus().toggleTaskList().run()}
                    title="Checklist"
                  >
                    <CheckSquare size={15} />
                  </button>

                  <span className="notes-tb-sep" />

                  <button
                    type="button"
                    className={`notes-tb-btn ${editor.isActive('blockquote') ? 'active' : ''}`}
                    onClick={() => editor.chain().focus().toggleBlockquote().run()}
                    title="Quote"
                  >
                    <Quote size={15} />
                  </button>
                  <button
                    type="button"
                    className={`notes-tb-btn ${editor.isActive('code') ? 'active' : ''}`}
                    onClick={() => editor.chain().focus().toggleCode().run()}
                    title="Inline code"
                  >
                    <Code size={15} />
                  </button>
                  <button
                    type="button"
                    className={`notes-tb-btn ${editor.isActive('codeBlock') ? 'active' : ''}`}
                    onClick={() => editor.chain().focus().toggleCodeBlock().run()}
                    title="Code block"
                  >
                    <Code2 size={15} />
                  </button>
                  <button
                    type="button"
                    className={`notes-tb-btn ${editor.isActive('link') ? 'active' : ''}`}
                    onClick={handleSetLink}
                    title="Link"
                  >
                    <Link2 size={15} />
                  </button>
                  <button
                    type="button"
                    className="notes-tb-btn"
                    onClick={() => editor.chain().focus().setHorizontalRule().run()}
                    title="Divider"
                  >
                    <Minus size={15} />
                  </button>

                  <span className="notes-tb-sep" />

                  <button
                    type="button"
                    className={`notes-tb-btn ${editor.isActive({ textAlign: 'left' }) ? 'active' : ''}`}
                    onClick={() => editor.chain().focus().setTextAlign('left').run()}
                    title="Align left"
                  >
                    <AlignLeft size={15} />
                  </button>
                  <button
                    type="button"
                    className={`notes-tb-btn ${editor.isActive({ textAlign: 'center' }) ? 'active' : ''}`}
                    onClick={() => editor.chain().focus().setTextAlign('center').run()}
                    title="Align center"
                  >
                    <AlignCenter size={15} />
                  </button>
                  <button
                    type="button"
                    className={`notes-tb-btn ${editor.isActive({ textAlign: 'right' }) ? 'active' : ''}`}
                    onClick={() => editor.chain().focus().setTextAlign('right').run()}
                    title="Align right"
                  >
                    <AlignRight size={15} />
                  </button>

                  <span className="notes-tb-sep" />

                  <button
                    type="button"
                    className="notes-tb-btn"
                    onClick={() => editor.chain().focus().unsetAllMarks().clearNodes().run()}
                    title="Clear formatting"
                  >
                    <RemoveFormatting size={15} />
                  </button>
                  <button
                    type="button"
                    className="notes-tb-btn"
                    onClick={() => editor.chain().focus().undo().run()}
                    disabled={!editor.can().undo()}
                    title="Undo (Ctrl+Z)"
                  >
                    <Undo2 size={15} />
                  </button>
                  <button
                    type="button"
                    className="notes-tb-btn"
                    onClick={() => editor.chain().focus().redo().run()}
                    disabled={!editor.can().redo()}
                    title="Redo"
                  >
                    <Redo2 size={15} />
                  </button>
                </div>
              )}

              <div className="notes-tag-bar">
                {viewMode === 'active' && (
                  <ResourceSlashInput
                    value={slashText}
                    onChange={setSlashText}
                    taggedResources={draftTagged}
                    onTagResource={(res) => {
                      setDraftTagged((prev) =>
                        prev.some((p) => p.id === res.id) ? prev : [...prev, res]
                      );
                      setSlashText('');
                    }}
                    onUntagResource={(id) =>
                      setDraftTagged((prev) => prev.filter((r) => r.id !== id))
                    }
                    placeholder="Type / to attach a D-Office resource to this note..."
                  />
                )}
                {viewMode === 'trash' && (
                  <TaggedResourcePills resources={draftTagged} />
                )}
              </div>

              <div className="notes-editor-scroll">
                <EditorContent editor={editor} />
              </div>

              <div className="notes-editor-footer">
                <span>Created {formatShortTime(selectedNote.createdAt)}</span>
                <span>Updated {formatShortTime(selectedNote.updatedAt)}</span>
              </div>
            </>
          )}
        </section>
      </div>

      <DoodleModal
        open={doodleOpen}
        initialStrokes={doodleInitialStrokes}
        onClose={() => {
          doodleApplyRef.current = null;
          setDoodleInitialStrokes(null);
          setDoodleOpen(false);
        }}
        onSave={handleSaveDoodle}
      />

      <Modal
        open={remindModalOpen}
        onClose={() => {
          if (!remindSaving) setRemindModalOpen(false);
        }}
        busy={remindSaving}
        ariaLabel="Remind me about this note"
      >
        <form
          onSubmit={handleCreateNoteReminder}
          style={{ display: 'flex', flexDirection: 'column', gap: 0 }}
        >
          <h3 style={{ margin: '0 0 8px' }}>Remind me about this note</h3>
          <p style={{ margin: '0 0 14px', fontSize: 13, color: 'var(--text-muted)' }}>
            {draftTitle || 'Untitled note'}
          </p>
          <label className="reminder-field">
            <span>Date & Time *</span>
            <input
              className="dc-input"
              type="datetime-local"
              value={remindWhen}
              onChange={(e) => setRemindWhen(e.target.value)}
              required
            />
          </label>
          <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 10, marginTop: 18 }}>
            <button
              type="button"
              className="dc-btn-outline"
              onClick={() => setRemindModalOpen(false)}
              disabled={remindSaving}
            >
              Cancel
            </button>
            <button type="submit" className="dc-btn-primary" disabled={remindSaving}>
              {remindSaving ? 'Scheduling...' : 'Create Reminder'}
            </button>
          </div>
        </form>
      </Modal>
    </main>
  );
}
