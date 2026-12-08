import { useCallback, useEffect, useMemo, useState } from 'react';
import { useNavigate, useParams } from 'react-router-dom';
import { QRCodeSVG } from 'qrcode.react';
import { X } from 'lucide-react';
import {
  getUsers,
  getGroups,
  createGroup,
  getGroupDetail,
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

  const loadListAndUsers = useCallback(async () => {
    try {
      setLoading(true);
      const [groupList, userList] = await Promise.all([getGroups(), getUsers()]);
      const list = Array.isArray(groupList) ? groupList : [];
      setGroups(list);
      setAllUsers(Array.isArray(userList) ? userList : []);
      setSelectedGroupId((prev) => prev || list[0]?.id || null);
    } catch (err) {
      setError(err.message || 'Unable to load groups.');
    } finally {
      setLoading(false);
    }
  }, []);

  const loadDetail = useCallback(async (id) => {
    if (!id) {
      setDetail(null);
      return;
    }
    try {
      const data = await getGroupDetail(id);
      setDetail(data);
    } catch (err) {
      setError(err.message || 'Unable to load group details.');
    }
  }, []);

  useEffect(() => {
    loadListAndUsers();
  }, [loadListAndUsers]);

  useEffect(() => {
    if (selectedGroupId) loadDetail(selectedGroupId);
  }, [selectedGroupId, loadDetail]);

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
      });
      setNewGroupName('');
      setNewGroupDesc('');
      setNewMemberIds([]);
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
                <strong>{g.name}</strong>
                <small>{g.memberCount} members · {g.taskCount} tasks</small>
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
              <div className="dc-page-head" style={{ marginBottom: 12 }}>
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
                    Members ({detail.members?.length || 0}):{' '}
                    {(detail.members || []).map((m) => m.name).join(', ')}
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

              {/* Any member can post/assign tasks */}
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
                  value={taskDesc}
                  onChange={setTaskDesc}
                  taggedResources={taskTaggedResources}
                  onTagResource={(res) => setTaskTaggedResources((prev) => [...prev, res])}
                  onUntagResource={(id) =>
                    setTaskTaggedResources((prev) => prev.filter((r) => r.id !== id))
                  }
                  placeholder="Instructions or notes (type / to tag a resource)..."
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

                      <div style={{ fontSize: 12.5, color: 'var(--text-muted)', marginTop: 4 }}>
                        Posted by {task.createdByName}
                        {task.assignees?.length > 0 &&
                          ` · Assigned to: ${task.assignees.map((a) => a.name).join(', ')}`}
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
    </main>
  );
}
