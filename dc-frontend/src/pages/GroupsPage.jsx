import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { useNavigate, useParams } from 'react-router-dom';
import { QRCodeSVG } from 'qrcode.react';
import { ImagePlus, RotateCcw, X } from 'lucide-react';
import {
  getUsers,
  getGroups,
  createGroup,
  getGroupDetail,
  uploadGroupBanner,
  resetGroupBanner,
  joinGroupByCode,
  addGroupMembers,
  deleteGroup,
  leaveGroup,
  createGroupTask,
  toggleTodoItem,
  addTodoItem,
  deleteTodoItem,
  toggleTaskCompletion,
  deleteGroupTask,
} from '../services/api';
import { useToast } from '../context/ToastContext';
import ResourceSlashInput from '../components/ResourceSlashInput';
import TaggedResourcePills from '../components/TaggedResourcePills';
import GroupBanner from '../components/GroupBanner';
import Avatar from '../components/Avatar';
import { emitDataUpdate, useAutoRefresh } from '../hooks/useAutoRefresh';
import '../styles/NewModules.css';

function formatDue(value) {
  if (!value) return 'No due date';
  const d = new Date(value);
  if (Number.isNaN(d.getTime())) return 'No due date';
  return d.toLocaleString('en-IN', {
    day: '2-digit',
    month: 'short',
    hour: '2-digit',
    minute: '2-digit',
  });
}

export default function GroupsPage() {
  const { inviteCode: routeInviteCode } = useParams();
  const navigate = useNavigate();
  const toast = useToast();

  const [groups, setGroups] = useState([]);
  const [allUsers, setAllUsers] = useState([]);
  const [selectedGroupId, setSelectedGroupId] = useState(null);
  const [detail, setDetail] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [statusMsg, setStatusMsg] = useState('');

  // Create group form
  const [showCreate, setShowCreate] = useState(false);
  const [newGroupName, setNewGroupName] = useState('');
  const [newGroupDesc, setNewGroupDesc] = useState('');
  const [newMemberIds, setNewMemberIds] = useState([]);
  const [newPrivateGroup, setNewPrivateGroup] = useState(false);
  const [newBannerColor, setNewBannerColor] = useState('');

  // Custom banner upload / 3:1 preview modal
  const bannerInputRef = useRef(null);
  const [bannerModalOpen, setBannerModalOpen] = useState(false);
  const [bannerFile, setBannerFile] = useState(null);
  const [bannerPreviewUrl, setBannerPreviewUrl] = useState('');
  const [bannerBusy, setBannerBusy] = useState(false);

  // Join by code
  const [joinCodeInput, setJoinCodeInput] = useState('');

  // Add members to active group
  const [showAddMembers, setShowAddMembers] = useState(false);
  const [extraMemberIds, setExtraMemberIds] = useState([]);

  // Create task form (available to ANY member)
  const [taskType, setTaskType] = useState('ASSIGNMENT');
  const [taskTitle, setTaskTitle] = useState('');
  const [taskDesc, setTaskDesc] = useState('');
  const [taskPriority, setTaskPriority] = useState('MEDIUM');
  const [taskDue, setTaskDue] = useState('');
  const [taskAssignees, setTaskAssignees] = useState([]);
  const [taskTaggedResources, setTaskTaggedResources] = useState([]);
  const [todoDraftItems, setTodoDraftItems] = useState(['']);
  const [inlineTodoText, setInlineTodoText] = useState({});

  const loadListAndUsers = useCallback(async ({ silent = false } = {}) => {
    try {
      if (!silent) {
        setLoading(true);
      }
      const [groupList, userList] = await Promise.all([getGroups(), getUsers()]);
      const list = Array.isArray(groupList) ? groupList : [];
      setGroups(list);
      setAllUsers(Array.isArray(userList) ? userList : []);
      setSelectedGroupId((prev) => {
        if (prev && list.some((g) => g.id === prev)) return prev;
        return list[0]?.id || null;
      });
    } catch (err) {
      if (!silent) {
        setError(err.message || 'Unable to load groups.');
      }
    } finally {
      if (!silent) {
        setLoading(false);
      }
    }
  }, []);

  const loadDetail = useCallback(async (id, { silent = false } = {}) => {
    if (!id) {
      setDetail(null);
      return;
    }
    try {
      const data = await getGroupDetail(id);
      setDetail(data);
    } catch (err) {
      if (!silent) {
        setError(err.message || 'Unable to load group details.');
      }
    }
  }, []);

  useEffect(() => {
    loadListAndUsers();
  }, [loadListAndUsers]);

  useEffect(() => {
    if (selectedGroupId) loadDetail(selectedGroupId);
  }, [selectedGroupId, loadDetail]);

  useAutoRefresh(
    () => {
      loadListAndUsers({ silent: true });
      if (selectedGroupId) loadDetail(selectedGroupId, { silent: true });
    },
    { intervalMs: 6000, scopes: ['groups'] }
  );

  // Auto-join if opened via /groups/join/:inviteCode
  useEffect(() => {
    if (!routeInviteCode) return;
    let active = true;
    (async () => {
      try {
        const joined = await joinGroupByCode(routeInviteCode);
        if (!active) return;
        setStatusMsg(`Joined group "${joined.name}"!`);
        await loadListAndUsers();
        setSelectedGroupId(joined.id);
        setDetail(joined);
        navigate('/groups', { replace: true });
      } catch (err) {
        if (active) setError(err.message || 'Invalid join link.');
      }
    })();
    return () => { active = false; };
  }, [routeInviteCode, loadListAndUsers, navigate]);

  const joinUrl = useMemo(() => {
    if (!detail?.inviteCode) return '';
    return `${window.location.origin}/groups/join/${detail.inviteCode}`;
  }, [detail?.inviteCode]);

  const nonMembers = useMemo(() => {
    const memberSet = new Set((detail?.members || []).map((m) => m.id));
    return allUsers.filter((u) => !memberSet.has(u.id));
  }, [allUsers, detail?.members]);

  function toggleId(list, setList, id) {
    setList(list.includes(id) ? list.filter((x) => x !== id) : [...list, id]);
  }

  async function handleCreateGroup(e) {
    e.preventDefault();
    if (!newGroupName.trim()) return;
    try {
      setError('');
      const created = await createGroup({
        name: newGroupName.trim(),
        description: newGroupDesc.trim(),
        memberIds: newMemberIds,
        privateGroup: newPrivateGroup,
        bannerColor: newBannerColor,
      });
      setNewGroupName('');
      setNewGroupDesc('');
      setNewMemberIds([]);
      setNewPrivateGroup(false);
      setNewBannerColor('');
      setShowCreate(false);
      setStatusMsg(`Created group "${created.name}".`);
      toast.success(`Group "${created.name}" created.`);
      await loadListAndUsers();
      setSelectedGroupId(created.id);
      setDetail(created);
    } catch (err) {
      const msg = err.message || 'Could not create group.';
      setError(msg);
      toast.error(msg);
    }
  }

  function handleSelectBannerFile(e) {
    const file = e.target.files?.[0];
    if (!file) return;
    const ext = (file.name.split('.').pop() || '').toLowerCase();
    if (!['png', 'jpg', 'jpeg', 'webp'].includes(ext)) {
      toast.error('Please select a PNG, JPG, or WEBP banner image.');
      return;
    }
    if (file.size > 2 * 1024 * 1024) {
      toast.error('Banner image must not exceed 2 MB.');
      return;
    }
    if (bannerPreviewUrl) URL.revokeObjectURL(bannerPreviewUrl);
    setBannerFile(file);
    setBannerPreviewUrl(URL.createObjectURL(file));
    setBannerModalOpen(true);
    e.target.value = '';
  }

  async function handleConfirmBannerUpload() {
    if (!detail || !bannerFile || bannerBusy) return;
    try {
      setBannerBusy(true);
      const updated = await uploadGroupBanner(detail.id, bannerFile);
      setDetail(updated);
      await loadListAndUsers();
      setBannerModalOpen(false);
      if (bannerPreviewUrl) URL.revokeObjectURL(bannerPreviewUrl);
      setBannerPreviewUrl('');
      setBannerFile(null);
      toast.success('Group banner updated.');
    } catch (err) {
      toast.error(err?.message || 'Unable to upload banner.');
    } finally {
      setBannerBusy(false);
    }
  }

  async function handleResetBanner() {
    if (!detail || bannerBusy) return;
    if (!window.confirm('Reset to the auto-generated banner?')) return;
    try {
      setBannerBusy(true);
      const updated = await resetGroupBanner(detail.id);
      setDetail(updated);
      await loadListAndUsers();
      toast.success('Group banner reset to auto-generated style.');
    } catch (err) {
      toast.error(err?.message || 'Unable to reset banner.');
    } finally {
      setBannerBusy(false);
    }
  }

  async function handleJoinCode(e) {
    e.preventDefault();
    const code = joinCodeInput.trim();
    if (!code) return;
    try {
      setError('');
      const joined = await joinGroupByCode(code);
      setJoinCodeInput('');
      setStatusMsg(`Joined "${joined.name}"!`);
      toast.success(`Joined "${joined.name}".`);
      await loadListAndUsers();
      setSelectedGroupId(joined.id);
      setDetail(joined);
    } catch (err) {
      const msg = err.message || 'Could not join group with that code.';
      setError(msg);
      toast.error(msg);
    }
  }

  async function handleAddExtraMembers(e) {
    e.preventDefault();
    if (!detail || extraMemberIds.length === 0) return;
    try {
      const updated = await addGroupMembers(detail.id, extraMemberIds);
      setDetail(updated);
      setExtraMemberIds([]);
      setShowAddMembers(false);
      toast.success('Members added and notified.');
      await loadListAndUsers();
    } catch (err) {
      const msg = err.message || 'Could not add members.';
      setError(msg);
      toast.error(msg);
    }
  }

  async function handleDeleteGroup(groupId, groupName) {
    if (!window.confirm(`Delete group "${groupName}"? This removes all members, tasks, and to-do lists permanently.`)) {
      return;
    }
    try {
      setError('');
      await deleteGroup(groupId);
      setGroups((prev) => prev.filter((g) => g.id !== groupId));
      setDetail(null);
      setSelectedGroupId(null);
      await loadListAndUsers();
      toast.success(`Deleted group "${groupName}".`);
    } catch (err) {
      const msg = err.message || 'Unable to delete group.';
      setError(msg);
      toast.error(msg);
    }
  }

  async function handleLeaveGroup(groupId, groupName) {
    if (!window.confirm(`Leave group "${groupName}"?`)) return;
    try {
      setError('');
      await leaveGroup(groupId);
      setGroups((prev) => prev.filter((g) => g.id !== groupId));
      setDetail(null);
      setSelectedGroupId(null);
      await loadListAndUsers();
      toast.success(`Left "${groupName}".`);
    } catch (err) {
      const msg = err.message || 'Unable to leave group.';
      setError(msg);
      toast.error(msg);
    }
  }

  async function handleCreateTask(e) {
    e.preventDefault();
    if (!detail || !taskTitle.trim()) return;

    const cleanTodos = todoDraftItems.map((s) => s.trim()).filter(Boolean);
    if (taskType === 'TODO_LIST' && cleanTodos.length === 0) {
      setError('Add at least one checklist item for a To-Do List.');
      return;
    }

    try {
      setError('');
      const updated = await createGroupTask(detail.id, {
        taskType,
        title: taskTitle.trim(),
        description: taskDesc.trim(),
        priority: taskPriority,
        dueAt: taskDue || null,
        assigneeIds: taskAssignees,
        taggedResourceIds: taskTaggedResources.map((r) => r.id),
        todoItems: taskType === 'TODO_LIST' ? cleanTodos : [],
      });
      setDetail(updated);
      setTaskTitle('');
      setTaskDesc('');
      setTaskDue('');
      setTaskAssignees([]);
      setTaskTaggedResources([]);
      setTodoDraftItems(['']);
      toast.success(`${taskType === 'ASSIGNMENT' ? 'Assignment' : 'To-Do List'} posted.`);
      await loadListAndUsers();
    } catch (err) {
      const msg = err.message || 'Could not post task.';
      setError(msg);
      toast.error(msg);
    }
  }

  async function handleToggleTodo(itemId) {
    try {
      await toggleTodoItem(itemId);
      await loadDetail(detail.id);
    } catch (err) {
      const msg = err.message || 'Could not update item.';
      setError(msg);
      toast.error(msg);
    }
  }

  async function handleAddInlineTodo(taskId) {
    const label = (inlineTodoText[taskId] || '').trim();
    if (!label) return;
    try {
      await addTodoItem(taskId, label);
      setInlineTodoText((prev) => ({ ...prev, [taskId]: '' }));
      await loadDetail(detail.id);
      toast.success('Checklist item added.');
    } catch (err) {
      const msg = err.message || 'Could not add checklist item.';
      setError(msg);
      toast.error(msg);
    }
  }

  async function handleDeleteTodoItem(itemId) {
    if (!window.confirm('Delete this checklist item?')) return;
    try {
      await deleteTodoItem(itemId);
      await loadDetail(detail.id);
      toast.success('Checklist item deleted.');
    } catch (err) {
      const msg = err.message || 'Could not delete checklist item.';
      setError(msg);
      toast.error(msg);
    }
  }

  async function handleToggleComplete(taskId) {
    try {
      await toggleTaskCompletion(taskId);
      await loadDetail(detail.id);
    } catch (err) {
      const msg = err.message || 'Could not update completion.';
      setError(msg);
      toast.error(msg);
    }
  }

  async function handleDeleteTask(taskId) {
    if (!window.confirm('Delete this task?')) return;
    try {
      await deleteGroupTask(taskId);
      await loadDetail(detail.id);
      await loadListAndUsers();
      toast.success('Task deleted.');
    } catch (err) {
      const msg = err.message || 'Could not delete task.';
      setError(msg);
      toast.error(msg);
    }
  }

  function copyJoinLink() {
    if (!joinUrl) return;
    navigator.clipboard?.writeText(joinUrl);
    setStatusMsg('Join link copied to clipboard.');
    toast.info('Join link copied to clipboard.');
  }

  return (
    <main className="dc-page">
      <div className="dc-page-head">
        <div>
          <span className="dc-eyebrow">COLLABORATIVE CLASSROOMS</span>
          <h1>Groups</h1>
          <p>Create classrooms, invite via user picker, join link or QR code, and assign tasks or to-do lists.</p>
        </div>

        <button
          type="button"
          className="dc-btn-primary"
          onClick={() => setShowCreate((v) => !v)}
        >
          {showCreate ? 'Close' : '+ Create Group'}
        </button>
      </div>

      {error && <div className="dc-error" style={{ marginBottom: 14 }}>{error}</div>}
      {statusMsg && (
        <div
          className="dc-card"
          style={{
            padding: '10px 14px',
            marginBottom: 14,
            background: 'var(--accent-soft)',
            borderColor: 'var(--accent-border)',
            color: 'var(--accent)',
          }}
        >
          {statusMsg}
        </div>
      )}

      {showCreate && (
        <form className="dc-card" style={{ padding: 20, marginBottom: 20 }} onSubmit={handleCreateGroup}>
          <h3 style={{ margin: '0 0 12px' }}>Create New Group</h3>
          <div style={{ display: 'grid', gap: 12 }}>
            <input
              className="dc-input"
              placeholder="Group / Classroom name *"
              value={newGroupName}
              onChange={(e) => setNewGroupName(e.target.value)}
              required
            />
            <textarea
              className="dc-textarea"
              rows={2}
              placeholder="Description (optional)"
              value={newGroupDesc}
              onChange={(e) => setNewGroupDesc(e.target.value)}
            />
            <div className="reminder-row-2">
              <label className="reminder-field">
                <span>Banner Color Theme</span>
                <select
                  className="dc-select"
                  value={newBannerColor}
                  onChange={(e) => setNewBannerColor(e.target.value)}
                >
                  <option value="">Unique Auto-Generated</option>
                  <option value="blue">Blue</option>
                  <option value="indigo">Indigo</option>
                  <option value="teal">Teal</option>
                  <option value="emerald">Emerald</option>
                  <option value="purple">Purple</option>
                  <option value="rose">Rose</option>
                  <option value="amber">Amber</option>
                  <option value="slate">Slate</option>
                </select>
              </label>
              <label className="user-picker-item" style={{ alignSelf: 'end', minHeight: 44 }}>
                <input
                  type="checkbox"
                  checked={newPrivateGroup}
                  onChange={(e) => setNewPrivateGroup(e.target.checked)}
                />
                <span>Private group</span>
              </label>
            </div>
            <div>
              <strong style={{ display: 'block', fontSize: 13, marginBottom: 6 }}>
                Select Registered Users to Add (optional — you can also share the Join Link / QR code)
              </strong>
              <div className="user-picker-grid">
                {allUsers.map((u) => (
                  <label className="user-picker-item" key={u.id}>
                    <input
                      type="checkbox"
                      checked={newMemberIds.includes(u.id)}
                      onChange={() => toggleId(newMemberIds, setNewMemberIds, u.id)}
                    />
                    <span>{u.name}</span>
                  </label>
                ))}
              </div>
            </div>
            <div>
              <button type="submit" className="dc-btn-primary">Create Group</button>
            </div>
          </div>
        </form>
      )}

      <div className="groups-layout">
        <aside className="dc-card group-list-card">
          <form onSubmit={handleJoinCode} style={{ display: 'flex', gap: 6, marginBottom: 14 }}>
            <input
              className="dc-input"
              placeholder="Enter invite code..."
              value={joinCodeInput}
              onChange={(e) => setJoinCodeInput(e.target.value)}
            />
            <button type="submit" className="dc-btn-secondary">Join</button>
          </form>

          <strong style={{ display: 'block', fontSize: 12, color: 'var(--text-muted)', marginBottom: 8 }}>
            MY GROUPS ({groups.length})
          </strong>

          {loading ? (
            <p style={{ fontSize: 13, color: 'var(--text-muted)' }}>Loading groups...</p>
          ) : groups.length ? (
            groups.map((g) => (
              <button
                key={g.id}
                type="button"
                className={`group-list-item${selectedGroupId === g.id ? ' active' : ''}`}
                onClick={() => setSelectedGroupId(g.id)}
              >
                <GroupBanner group={g} variant="compact" />
                <div className="group-list-item-body">
                  <strong>{g.name}</strong>
                  <small>
                    {g.memberCount} members · {g.taskCount} tasks
                    {g.privateGroup ? ' · Private' : ''}
                  </small>
                </div>
              </button>
            ))
          ) : (
            <p style={{ fontSize: 13, color: 'var(--text-muted)' }}>
              No groups yet. Create one or join with a code/QR.
            </p>
          )}
        </aside>

        <section className="dc-card group-detail-card">
          {detail ? (
            <>
              <GroupBanner
                group={detail}
                variant="header"
                title={detail.name}
                subtitle={detail.description || ''}
                actions={
                  detail.owner ? (
                    <>
                      <input
                        ref={bannerInputRef}
                        type="file"
                        accept=".png,.jpg,.jpeg,.webp,image/png,image/jpeg,image/webp"
                        hidden
                        onChange={handleSelectBannerFile}
                      />
                      <button
                        type="button"
                        className="group-banner-action-btn"
                        onClick={() => bannerInputRef.current?.click()}
                        disabled={bannerBusy}
                        title="Upload custom 3:1 banner (max 2 MB)"
                      >
                        <ImagePlus size={14} />
                        <span>Banner</span>
                      </button>
                      {detail.hasCustomBanner && (
                        <button
                          type="button"
                          className="group-banner-action-btn"
                          onClick={handleResetBanner}
                          disabled={bannerBusy}
                          title="Reset to auto-generated banner"
                        >
                          <RotateCcw size={14} />
                          <span>Reset</span>
                        </button>
                      )}
                    </>
                  ) : null
                }
              />

              <div className="dc-page-head" style={{ marginBottom: 12, marginTop: 14 }}>
                <div>
                  <h2 style={{ margin: 0 }}>{detail.name}</h2>
                  {detail.description && (
                    <p style={{ margin: '4px 0 0', color: 'var(--text-secondary)', fontSize: 14 }}>
                      {detail.description}
                    </p>
                  )}
                </div>
                <div style={{ display: 'flex', flexWrap: 'wrap', gap: 8 }}>
                  <button
                    type="button"
                    className="dc-btn-secondary"
                    onClick={() => setShowAddMembers((v) => !v)}
                  >
                    {showAddMembers ? 'Hide Members Picker' : '+ Add Users'}
                  </button>
                  {detail.owner ? (
                    <button
                      type="button"
                      className="dc-btn-danger"
                      onClick={() => handleDeleteGroup(detail.id, detail.name)}
                    >
                      Delete Group
                    </button>
                  ) : (
                    <button
                      type="button"
                      className="dc-btn-secondary"
                      onClick={() => handleLeaveGroup(detail.id, detail.name)}
                    >
                      Leave Group
                    </button>
                  )}
                </div>
              </div>

              <div className="group-invite-box">
                <div style={{ flex: 1, minWidth: 220 }}>
                  <span className="dc-eyebrow">INVITE BY LINK OR QR CODE</span>
                  <div style={{ fontSize: 14, marginBottom: 8 }}>
                    Invite Code: <strong>{detail.inviteCode}</strong>
                  </div>
                  <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap', alignItems: 'center' }}>
                    <input
                      className="dc-input"
                      readOnly
                      value={joinUrl}
                      style={{ maxWidth: 340, fontSize: 12.5 }}
                    />
                    <button type="button" className="dc-btn-secondary" onClick={copyJoinLink}>
                      Copy Link
                    </button>
                  </div>
                  <div style={{ marginTop: 10, fontSize: 12.5, color: 'var(--text-secondary)' }}>
                    Members ({detail.members?.length || 0}):
                    <div className="dc-member-chip-row">
                      {(detail.members || []).map((m) => (
                        <span key={m.id} className="dc-member-chip">
                          <Avatar src={m.avatarUrl} name={m.name} size={22} />
                          <span>{m.name}</span>
                        </span>
                      ))}
                    </div>
                  </div>
                </div>

                {joinUrl && (
                  <div className="group-qr-wrap" title="Scan to join group">
                    <QRCodeSVG value={joinUrl} size={96} fgColor="#14252c" bgColor="#ffffff" />
                  </div>
                )}
              </div>

              {showAddMembers && (
                <form onSubmit={handleAddExtraMembers} style={{ marginBottom: 18 }}>
                  <strong style={{ display: 'block', fontSize: 13, marginBottom: 6 }}>
                    Add Registered Users to {detail.name}
                  </strong>
                  {nonMembers.length ? (
                    <>
                      <div className="user-picker-grid">
                        {nonMembers.map((u) => (
                          <label className="user-picker-item" key={u.id}>
                            <input
                              type="checkbox"
                              checked={extraMemberIds.includes(u.id)}
                              onChange={() => toggleId(extraMemberIds, setExtraMemberIds, u.id)}
                            />
                            <span>{u.name}</span>
                          </label>
                        ))}
                      </div>
                      <button type="submit" className="dc-btn-primary" style={{ marginTop: 10 }}>
                        Add Selected
                      </button>
                    </>
                  ) : (
                    <p style={{ fontSize: 13, color: 'var(--text-muted)' }}>All registered users are already members.</p>
                  )}
                </form>
              )}

              {/* Only group owner or admin can post/assign tasks */}
              {detail.owner ? (
                <form
                  onSubmit={handleCreateTask}
                  style={{
                    padding: 16,
                    borderRadius: 14,
                    border: '1px solid var(--border)',
                    background: 'var(--surface-muted)',
                    marginBottom: 20,
                    display: 'grid',
                    gap: 10,
                  }}
                >
                  <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: 10 }}>
                    <strong>Post / Assign Task in Group</strong>
                    <div style={{ display: 'flex', gap: 8 }}>
                      <button
                        type="button"
                        className={taskType === 'ASSIGNMENT' ? 'dc-btn-primary' : 'dc-btn-secondary'}
                        onClick={() => setTaskType('ASSIGNMENT')}
                      >
                        Assignment
                      </button>
                      <button
                        type="button"
                        className={taskType === 'TODO_LIST' ? 'dc-btn-primary' : 'dc-btn-secondary'}
                        onClick={() => setTaskType('TODO_LIST')}
                      >
                        To-Do List
                      </button>
                    </div>
                  </div>

                  <div className="group-task-form-row">
                    <input
                      className="dc-input"
                      placeholder={taskType === 'ASSIGNMENT' ? 'Assignment title *' : 'To-Do list title *'}
                      value={taskTitle}
                      onChange={(e) => setTaskTitle(e.target.value)}
                      required
                    />
                    <select
                      className="dc-select"
                      value={taskPriority}
                      onChange={(e) => setTaskPriority(e.target.value)}
                      aria-label="Priority"
                    >
                      <option value="LOW">Low Priority</option>
                      <option value="MEDIUM">Medium</option>
                      <option value="HIGH">High Priority</option>
                    </select>
                    <input
                      className="dc-input"
                      type="datetime-local"
                      value={taskDue}
                      onChange={(e) => setTaskDue(e.target.value)}
                      aria-label="Due date"
                    />
                  </div>

                  <ResourceSlashInput
                    multiline
                    allowFileUpload
                    value={taskDesc}
                    onChange={setTaskDesc}
                    taggedResources={taskTaggedResources}
                    onTagResource={(res) => setTaskTaggedResources((prev) => [...prev, res])}
                    onUntagResource={(id) =>
                      setTaskTaggedResources((prev) => prev.filter((r) => r.id !== id))
                    }
                    placeholder="Instructions, type / for resources, or attach files via paperclip / drag-drop..."
                  />

                {taskType === 'TODO_LIST' && (
                  <div style={{ display: 'grid', gap: 6 }}>
                    <strong style={{ fontSize: 12.5 }}>Checklist Items</strong>
                    {todoDraftItems.map((item, idx) => (
                      <div key={idx} style={{ display: 'flex', gap: 6 }}>
                        <input
                          className="dc-input"
                          placeholder={`Task item ${idx + 1}`}
                          value={item}
                          onChange={(e) => {
                            const next = [...todoDraftItems];
                            next[idx] = e.target.value;
                            setTodoDraftItems(next);
                          }}
                        />
                        {todoDraftItems.length > 1 && (
                          <button
                            type="button"
                            className="dc-icon-close"
                            aria-label="Remove checklist item"
                            onClick={() =>
                              setTodoDraftItems(todoDraftItems.filter((_, i) => i !== idx))
                            }
                          >
                            <X size={15} strokeWidth={2.3} />
                          </button>
                        )}
                      </div>
                    ))}
                    <div>
                      <button
                        type="button"
                        className="dc-btn-secondary"
                        onClick={() => setTodoDraftItems([...todoDraftItems, ''])}
                      >
                        + Add Checklist Item
                      </button>
                    </div>
                  </div>
                )}

                <div>
                  <small style={{ display: 'block', color: 'var(--text-secondary)', marginBottom: 6 }}>
                    Assign to specific members (leave unchecked for everyone):
                  </small>
                  <div style={{ display: 'flex', flexWrap: 'wrap', gap: 8 }}>
                    {(detail.members || []).map((m) => (
                      <label className="user-picker-item" key={m.id}>
                        <input
                          type="checkbox"
                          checked={taskAssignees.includes(m.id)}
                          onChange={() => toggleId(taskAssignees, setTaskAssignees, m.id)}
                        />
                        <span>{m.name}</span>
                      </label>
                    ))}
                  </div>
                </div>

                <div>
                  <button type="submit" className="dc-btn-primary">
                    Post {taskType === 'ASSIGNMENT' ? 'Assignment' : 'To-Do List'}
                  </button>
                </div>
              </form>
              ) : (
                <div className="group-readonly-note">
                  Only the group owner or an admin can assign tasks or post assignments in this group.
                </div>
              )}

              {/* Group Task Feed */}
              <h3 style={{ margin: '0 0 12px' }}>Tasks & Classwork ({detail.tasks?.length || 0})</h3>

              {detail.tasks?.length ? (
                detail.tasks.map((task) => {
                  const totalTodos = task.todoItems?.length || 0;
                  const doneTodos = (task.todoItems || []).filter((t) => t.completed).length;

                  return (
                    <article className="group-task-card" key={task.id}>
                      <div className="group-task-top">
                        <div style={{ display: 'flex', gap: 8, alignItems: 'center', flexWrap: 'wrap' }}>
                          <span className={`dc-badge ${task.taskType === 'TODO_LIST' ? 'mint' : 'sky'}`}>
                            {task.taskType === 'TODO_LIST' ? 'To-Do List' : 'Assignment'}
                          </span>
                          <span className={`dc-badge ${(task.priority || 'medium').toLowerCase()}`}>
                            {task.priority || 'MEDIUM'}
                          </span>
                          <strong
                            className={task.taskType === 'ASSIGNMENT' && task.completedByMe ? 'dc-strike' : ''}
                            style={{ fontSize: 16.5 }}
                          >
                            {task.title}
                          </strong>
                        </div>

                        <div style={{ display: 'flex', gap: 8, alignItems: 'center', flexWrap: 'wrap' }}>
                          <small style={{ color: 'var(--text-muted)' }}>Due: {formatDue(task.dueAt)}</small>
                          {task.canDelete && (
                            <button
                              type="button"
                              className="dc-btn-danger"
                              onClick={() => handleDeleteTask(task.id)}
                            >
                              Delete
                            </button>
                          )}
                        </div>
                      </div>

                      <div className="dc-inline-avatar-row" style={{ fontSize: 12.5, color: 'var(--text-muted)', marginTop: 6, flexWrap: 'wrap' }}>
                        <Avatar src={task.createdByAvatarUrl} name={task.createdByName} size={20} />
                        <span>
                          Posted by {task.createdByName}
                          {task.assignees?.length > 0 &&
                            ` · Assigned to: ${task.assignees.map((a) => a.name).join(', ')}`}
                        </span>
                      </div>

                      {task.description && (
                        <p style={{ margin: '10px 0 6px', fontSize: 14, whiteSpace: 'pre-wrap' }}>
                          {task.description}
                        </p>
                      )}

                      <TaggedResourcePills resources={task.taggedResources} />

                      {task.taskType === 'TODO_LIST' ? (
                        <div style={{ marginTop: 10 }}>
                          <small style={{ color: 'var(--text-secondary)', fontWeight: 600 }}>
                            Progress: {doneTodos} / {totalTodos} completed
                          </small>
                          <ul className="todo-checklist">
                            {(task.todoItems || []).map((item) => (
                              <li key={item.id} className={item.completed ? 'done' : ''}>
                                <label style={{ flex: 1 }}>
                                  <input
                                    type="checkbox"
                                    checked={item.completed}
                                    onChange={() => handleToggleTodo(item.id)}
                                  />
                                  <span>{item.label}</span>
                                </label>
                                {item.canDelete && (
                                  <button
                                    type="button"
                                    className="dc-icon-close"
                                    aria-label={`Delete ${item.label}`}
                                    title="Delete item"
                                    onClick={() => handleDeleteTodoItem(item.id)}
                                  >
                                    <X size={14} strokeWidth={2.2} />
                                  </button>
                                )}
                              </li>
                            ))}
                          </ul>
                          <form
                            onSubmit={(e) => {
                              e.preventDefault();
                              handleAddInlineTodo(task.id);
                            }}
                            style={{ display: 'flex', gap: 6, marginTop: 10 }}
                          >
                            <input
                              className="dc-input"
                              placeholder="Add another checklist item..."
                              value={inlineTodoText[task.id] || ''}
                              onChange={(e) =>
                                setInlineTodoText((prev) => ({
                                  ...prev,
                                  [task.id]: e.target.value,
                                }))
                              }
                            />
                            <button type="submit" className="dc-btn-secondary">
                              Add
                            </button>
                          </form>
                        </div>
                      ) : (
                        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', flexWrap: 'wrap', gap: 8, marginTop: 12 }}>
                          <small style={{ color: 'var(--text-secondary)' }}>
                            {task.completedCount} / {task.totalMembers} members completed
                          </small>
                          <button
                            type="button"
                            className={task.completedByMe ? 'dc-btn-secondary' : 'dc-btn-primary'}
                            onClick={() => handleToggleComplete(task.id)}
                          >
                            {task.completedByMe ? '✓ Completed (Undo)' : 'Mark Completed'}
                          </button>
                        </div>
                      )}
                    </article>
                  );
                })
              ) : (
                <p style={{ color: 'var(--text-muted)', fontSize: 14 }}>
                  No tasks posted yet. Any member can assign a task or create a to-do list above.
                </p>
              )}
            </>
          ) : (
            <div className="chat-empty-state" style={{ minHeight: 340 }}>
              <div>
                <strong>Select or create a group</strong>
                <p style={{ fontSize: 13 }}>
                  Create classrooms by picking registered users or sharing a Join Link & QR code.
                </p>
              </div>
            </div>
          )}
        </section>
      </div>
      {bannerModalOpen && (
        <div
          className="dc-modal-backdrop"
          role="presentation"
          onMouseDown={(e) => {
            if (e.target === e.currentTarget && !bannerBusy) {
              setBannerModalOpen(false);
            }
          }}
        >
          <div className="dc-modal-card" style={{ maxWidth: 540 }}>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 12 }}>
              <h3 style={{ margin: 0 }}>Banner Preview (3:1 Crop)</h3>
              <button
                type="button"
                className="dc-icon-close"
                aria-label="Close banner preview"
                onClick={() => setBannerModalOpen(false)}
                disabled={bannerBusy}
              >
                <X size={16} />
              </button>
            </div>
            <p style={{ margin: '0 0 12px', fontSize: 13.5, color: 'var(--text-secondary)' }}>
              Preview how your custom image fills the 3:1 group banner before saving.
            </p>
            <div className="group-banner-preview-box">
              {bannerPreviewUrl && (
                <img src={bannerPreviewUrl} alt="Group banner 3:1 preview" />
              )}
            </div>
            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8, marginTop: 16 }}>
              <button
                type="button"
                className="dc-btn-secondary"
                onClick={() => setBannerModalOpen(false)}
                disabled={bannerBusy}
              >
                Cancel
              </button>
              <button
                type="button"
                className="dc-btn-primary"
                onClick={handleConfirmBannerUpload}
                disabled={bannerBusy}
              >
                {bannerBusy ? 'Saving...' : 'Save Banner'}
              </button>
            </div>
          </div>
        </div>
      )}
    </main>
  );
}
