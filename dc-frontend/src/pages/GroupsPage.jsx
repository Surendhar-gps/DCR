import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { useNavigate, useParams, useSearchParams } from 'react-router-dom';
import { QRCodeSVG } from 'qrcode.react';
import {
  ImagePlus,
  Lock,
  LockOpen,
  RotateCcw,
  Search,
  Shield,
  X,
} from 'lucide-react';
import {
  getUsers,
  getGroups,
  createGroup,
  getGroupDetail,
  unlockPrivateGroup,
  setGroupPrivacy,
  clearGroupAccessToken,
  clearAllGroupAccessTokens,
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
import { useAuth } from '../context/AuthContext';
import { useToast } from '../context/ToastContext';
import ResourceSlashInput from '../components/ResourceSlashInput';
import TaggedResourcePills from '../components/TaggedResourcePills';
import GroupBanner from '../components/GroupBanner';
import Avatar from '../components/Avatar';
import { EyeIcon, EyeOffIcon } from '../components/icons';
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

function UserPickerList({
  users,
  selectedIds,
  onToggle,
  loading = false,
  emptyMessage = 'No other registered users yet. Share the join link or QR code instead.',
}) {
  const [query, setQuery] = useState('');

  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    if (!q) return users;
    return users.filter(
      (u) =>
        (u.name || '').toLowerCase().includes(q) ||
        (u.email || '').toLowerCase().includes(q) ||
        (u.campus || '').toLowerCase().includes(q)
    );
  }, [users, query]);

  if (loading) {
    return (
      <div className="user-picker-box" aria-busy="true">
        <div className="user-picker-skeleton" />
        <div className="user-picker-skeleton" />
        <div className="user-picker-skeleton" />
      </div>
    );
  }

  if (!users || users.length === 0) {
    return <div className="user-picker-empty">{emptyMessage}</div>;
  }

  return (
    <div className="user-picker-box">
      <div className="user-picker-search-wrap">
        <Search size={15} aria-hidden="true" />
        <input
          type="search"
          className="dc-input"
          placeholder="Search registered users..."
          value={query}
          onChange={(e) => setQuery(e.target.value)}
        />
      </div>

      {filtered.length === 0 ? (
        <div className="user-picker-empty">No registered users match &ldquo;{query}&rdquo;.</div>
      ) : (
        <div className="user-picker-grid">
          {filtered.map((u) => (
            <label className="user-picker-item" key={u.id}>
              <input
                type="checkbox"
                checked={selectedIds.includes(u.id)}
                onChange={() => onToggle(u.id)}
              />
              <Avatar src={u.avatarUrl} name={u.name} size={28} />
              <div className="user-picker-item-meta">
                <span>{u.name}</span>
                {(u.campus || u.email) && <small>{u.campus || u.email}</small>}
              </div>
            </label>
          ))}
        </div>
      )}
    </div>
  );
}

export default function GroupsPage() {
  const { inviteCode: routeInviteCode, groupId: routeGroupId } = useParams();
  const [searchParams] = useSearchParams();
  const navigate = useNavigate();
  const toast = useToast();
  const { logout } = useAuth();

  const detailSectionRef = useRef(null);
  const bannerInputRef = useRef(null);
  const pendingRetryRef = useRef(null);

  const [groups, setGroups] = useState([]);
  const [allUsers, setAllUsers] = useState([]);
  const [usersLoading, setUsersLoading] = useState(true);
  const [selectedGroupId, setSelectedGroupId] = useState(null);
  const [detail, setDetail] = useState(null);
  const [lockedGroupMeta, setLockedGroupMeta] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [statusMsg, setStatusMsg] = useState('');

  // Unlock modal for private groups
  const [unlockModal, setUnlockModal] = useState({
    open: false,
    mode: 'open', // 'open' | 'join'
    groupId: null,
    groupName: '',
    inviteCode: '',
    error: '',
    loading: false,
  });
  const [unlockCode, setUnlockCode] = useState('');
  const [showUnlockCode, setShowUnlockCode] = useState(false);

  // Create group modal
  const [showCreate, setShowCreate] = useState(false);
  const [creatingGroup, setCreatingGroup] = useState(false);
  const [newGroupName, setNewGroupName] = useState('');
  const [newGroupDesc, setNewGroupDesc] = useState('');
  const [newMemberIds, setNewMemberIds] = useState([]);
  const [newPrivateGroup, setNewPrivateGroup] = useState(false);
  const [newBannerColor, setNewBannerColor] = useState('');

  // Custom banner upload / 3:1 preview modal
  const [bannerModalOpen, setBannerModalOpen] = useState(false);
  const [bannerFile, setBannerFile] = useState(null);
  const [bannerPreviewUrl, setBannerPreviewUrl] = useState('');
  const [bannerBusy, setBannerBusy] = useState(false);

  // Join by code
  const [joinCodeInput, setJoinCodeInput] = useState('');

  // Add members to active group
  const [showAddMembers, setShowAddMembers] = useState(false);
  const [extraMemberIds, setExtraMemberIds] = useState([]);

  // Create task form
  const [taskType, setTaskType] = useState('ASSIGNMENT');
  const [taskTitle, setTaskTitle] = useState('');
  const [taskDesc, setTaskDesc] = useState('');
  const [taskPriority, setTaskPriority] = useState('MEDIUM');
  const [taskDue, setTaskDue] = useState('');
  const [taskAssignees, setTaskAssignees] = useState([]);
  const [taskTaggedResources, setTaskTaggedResources] = useState([]);
  const [todoDraftItems, setTodoDraftItems] = useState(['']);
  const [inlineTodoText, setInlineTodoText] = useState({});

  const requestedGroupParam = routeGroupId || searchParams.get('group');

  useEffect(() => {
    if (!statusMsg) return undefined;
    const t = window.setTimeout(() => setStatusMsg(''), 4500);
    return () => window.clearTimeout(t);
  }, [statusMsg]);

  const openUnlockPrompt = useCallback(
    ({ mode = 'open', groupId = null, groupName = '', inviteCode = '', retry = null }) => {
      pendingRetryRef.current = retry;
      setUnlockCode('');
      setShowUnlockCode(false);
      setUnlockModal({
        open: true,
        mode,
        groupId,
        groupName,
        inviteCode,
        error: '',
        loading: false,
      });
    },
    []
  );

  const loadListAndUsers = useCallback(async ({ silent = false } = {}) => {
    try {
      if (!silent) {
        setLoading(true);
        setUsersLoading(true);
      }
      const [groupList, userList] = await Promise.all([getGroups(), getUsers()]);
      const list = Array.isArray(groupList) ? groupList : [];
      setGroups(list);
      setAllUsers(Array.isArray(userList) ? userList : []);

      setSelectedGroupId((prev) => {
        if (prev && list.some((g) => g.id === prev)) return prev;
        if (requestedGroupParam) {
          const parsed = Number(requestedGroupParam);
          if (list.some((g) => g.id === parsed)) return parsed;
        }
        return list[0]?.id || null;
      });
      return list;
    } catch (err) {
      if (!silent) {
        setError(err.message || 'Unable to load groups.');
      }
      return [];
    } finally {
      if (!silent) {
        setLoading(false);
        setUsersLoading(false);
      }
    }
  }, [requestedGroupParam]);

  const loadDetail = useCallback(
    async (id, { silent = false, promptOnLock = !silent } = {}) => {
      if (!id) {
        setDetail(null);
        setLockedGroupMeta(null);
        return null;
      }
      try {
        const data = await getGroupDetail(id);
        setDetail(data);
        setLockedGroupMeta(null);
        return data;
      } catch (err) {
        if (err?.code === 'private_group_locked') {
          clearGroupAccessToken(id);
          setDetail(null);
          const groupMeta = {
            id: err.groupId || id,
            name: err.groupName || 'Private Group',
          };
          setLockedGroupMeta(groupMeta);
          if (promptOnLock) {
            openUnlockPrompt({
              mode: 'open',
              groupId: groupMeta.id,
              groupName: groupMeta.name,
              retry: () => loadDetail(groupMeta.id, { silent: false, promptOnLock: true }),
            });
          }
          return null;
        }
        if (!silent) {
          setError(err.message || 'Unable to load group details.');
        }
        return null;
      }
    },
    [openUnlockPrompt]
  );

  const handleLockedApiError = useCallback(
    (err, retryFn, fallbackMeta = {}) => {
      if (err?.code === 'private_group_locked') {
        const gid = err.groupId || fallbackMeta.groupId || selectedGroupId;
        clearGroupAccessToken(gid);
        openUnlockPrompt({
          mode: err.joinRequired ? 'join' : 'open',
          groupId: gid,
          groupName: err.groupName || fallbackMeta.groupName || detail?.name || 'Private Group',
          inviteCode: err.inviteCode || fallbackMeta.inviteCode || '',
          retry: retryFn,
        });
        return true;
      }
      return false;
    },
    [openUnlockPrompt, selectedGroupId, detail?.name]
  );

  useEffect(() => {
    clearAllGroupAccessTokens();
    const onPageHide = () => clearAllGroupAccessTokens();
    window.addEventListener('pagehide', onPageHide);
    return () => {
      window.removeEventListener('pagehide', onPageHide);
      clearAllGroupAccessTokens();
    };
  }, []);

  useEffect(() => {
    loadListAndUsers();
  }, [loadListAndUsers]);

  useEffect(() => {
    if (!selectedGroupId) {
      setDetail(null);
      setLockedGroupMeta(null);
      return;
    }
    const summary = groups.find((g) => g.id === selectedGroupId);
    const shouldPrompt =
      Boolean(requestedGroupParam && Number(requestedGroupParam) === selectedGroupId) ||
      Boolean(summary && !(summary.privateGroup && summary.locked));

    if (summary?.privateGroup && summary?.locked) {
      setDetail(null);
      setLockedGroupMeta({ id: summary.id, name: summary.name });
      if (requestedGroupParam && Number(requestedGroupParam) === summary.id) {
        openUnlockPrompt({
          mode: 'open',
          groupId: summary.id,
          groupName: summary.name,
          retry: () => loadDetail(summary.id, { silent: false, promptOnLock: true }),
        });
      }
      return;
    }

    loadDetail(selectedGroupId, { silent: false, promptOnLock: shouldPrompt });
  }, [selectedGroupId, loadDetail, requestedGroupParam]);

  useAutoRefresh(
    () => {
      loadListAndUsers({ silent: true });
      if (selectedGroupId && !lockedGroupMeta) {
        loadDetail(selectedGroupId, { silent: true, promptOnLock: false });
      }
    },
    { intervalMs: 7000, scopes: ['groups'] }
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
        toast.success(`Joined "${joined.name}".`);
        await loadListAndUsers({ silent: true });
        setSelectedGroupId(joined.id);
        setDetail(joined);
        setLockedGroupMeta(null);
        navigate('/groups', { replace: true });
      } catch (err) {
        if (!active) return;
        if (err?.code === 'private_group_locked') {
          openUnlockPrompt({
            mode: 'join',
            groupId: err.groupId,
            groupName: err.groupName || 'Private Group',
            inviteCode: err.inviteCode || routeInviteCode,
          });
        } else {
          setError(err.message || 'Invalid join link.');
        }
      }
    })();
    return () => {
      active = false;
    };
  }, [routeInviteCode, loadListAndUsers, navigate, openUnlockPrompt, toast]);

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

  function handleSelectGroupCard(g) {
    if (requestedGroupParam) {
      navigate('/groups', { replace: true });
    }
    if (selectedGroupId && selectedGroupId !== g.id) {
      clearGroupAccessToken(selectedGroupId);
      setGroups((prev) =>
        prev.map((item) =>
          item.id === selectedGroupId && item.privateGroup
            ? { ...item, locked: true, memberCount: null, taskCount: null, inviteCode: null, description: null }
            : item
        )
      );
    }
    setSelectedGroupId(g.id);
    if (g.privateGroup && (g.locked || selectedGroupId !== g.id)) {
      setDetail(null);
      setLockedGroupMeta({ id: g.id, name: g.name });
      openUnlockPrompt({
        mode: 'open',
        groupId: g.id,
        groupName: g.name,
        retry: () => loadDetail(g.id, { silent: false, promptOnLock: true }),
      });
    } else {
      loadDetail(g.id, { silent: false, promptOnLock: true });
    }
    window.setTimeout(() => {
      detailSectionRef.current?.scrollIntoView({ behavior: 'smooth', block: 'nearest' });
    }, 60);
  }

  async function handleUnlockSubmit(e) {
    e.preventDefault();
    if (!unlockCode || unlockModal.loading) return;

    setUnlockModal((prev) => ({ ...prev, loading: true, error: '' }));
    try {
      if (unlockModal.mode === 'join') {
        const joined = await joinGroupByCode(unlockModal.inviteCode, unlockCode);
        setUnlockModal((prev) => ({ ...prev, open: false, loading: false }));
        setUnlockCode('');
        setJoinCodeInput('');
        setStatusMsg(`Joined "${joined.name}"!`);
        toast.success(`Joined "${joined.name}".`);
        await loadListAndUsers({ silent: true });
        setSelectedGroupId(joined.id);
        setDetail(joined);
        setLockedGroupMeta(null);
        if (routeInviteCode) navigate('/groups', { replace: true });
      } else {
        const res = await unlockPrivateGroup(unlockModal.groupId, unlockCode);
        const unlockedDetail = res?.group;
        setUnlockModal((prev) => ({ ...prev, open: false, loading: false }));
        setUnlockCode('');
        setLockedGroupMeta(null);
        if (unlockedDetail) {
          setDetail(unlockedDetail);
          setSelectedGroupId(unlockedDetail.id);
        }
        await loadListAndUsers({ silent: true });
        if (typeof pendingRetryRef.current === 'function') {
          const fn = pendingRetryRef.current;
          pendingRetryRef.current = null;
          await fn();
        }
      }
    } catch (err) {
      setUnlockModal((prev) => ({
        ...prev,
        loading: false,
        error: err?.message || 'Incorrect login code. Please try again.',
      }));
    }
  }

  function handleLockNow() {
    if (!detail?.id) return;
    clearGroupAccessToken(detail.id);
    setLockedGroupMeta({ id: detail.id, name: detail.name });
    setDetail(null);
    loadListAndUsers({ silent: true });
    toast.info(`Locked "${detail.name}".`);
  }

  async function handleTogglePrivacy() {
    if (!detail) return;
    const nextPrivate = !detail.privateGroup;
    try {
      const res = await setGroupPrivacy(detail.id, nextPrivate);
      await loadListAndUsers({ silent: true });
      if (res?.locked) {
        setDetail(null);
        setLockedGroupMeta({ id: detail.id, name: detail.name });
        toast.success('Group is now private and locked.');
      } else if (res?.group) {
        setDetail(res.group);
        setLockedGroupMeta(null);
        toast.success('Group is now public.');
      }
    } catch (err) {
      if (!handleLockedApiError(err, handleTogglePrivacy, { groupId: detail.id, groupName: detail.name })) {
        toast.error(err.message || 'Could not update group privacy.');
      }
    }
  }

  async function handleCreateGroup(e) {
    e.preventDefault();
    if (!newGroupName.trim() || creatingGroup) return;
    try {
      setCreatingGroup(true);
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
      await loadListAndUsers({ silent: true });
      setSelectedGroupId(created.id);
      if (created.privateGroup) {
        clearGroupAccessToken(created.id);
        setDetail(null);
        setLockedGroupMeta({ id: created.id, name: created.name });
        openUnlockPrompt({
          mode: 'open',
          groupId: created.id,
          groupName: created.name,
          retry: () => loadDetail(created.id, { silent: false, promptOnLock: true }),
        });
      } else {
        setDetail(created);
        setLockedGroupMeta(null);
      }
      window.setTimeout(() => {
        detailSectionRef.current?.scrollIntoView({ behavior: 'smooth', block: 'start' });
      }, 100);
    } catch (err) {
      const msg = err.message || 'Could not create group.';
      setError(msg);
      toast.error(msg);
    } finally {
      setCreatingGroup(false);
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
      await loadListAndUsers({ silent: true });
      setBannerModalOpen(false);
      if (bannerPreviewUrl) URL.revokeObjectURL(bannerPreviewUrl);
      setBannerPreviewUrl('');
      setBannerFile(null);
      toast.success('Group banner updated.');
    } catch (err) {
      if (!handleLockedApiError(err, handleConfirmBannerUpload, { groupId: detail.id, groupName: detail.name })) {
        toast.error(err?.message || 'Unable to upload banner.');
      }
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
      await loadListAndUsers({ silent: true });
      toast.success('Group banner reset to auto-generated style.');
    } catch (err) {
      if (!handleLockedApiError(err, handleResetBanner, { groupId: detail.id, groupName: detail.name })) {
        toast.error(err?.message || 'Unable to reset banner.');
      }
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
      await loadListAndUsers({ silent: true });
      setSelectedGroupId(joined.id);
      setDetail(joined);
      setLockedGroupMeta(null);
    } catch (err) {
      if (err?.code === 'private_group_locked') {
        openUnlockPrompt({
          mode: 'join',
          groupId: err.groupId,
          groupName: err.groupName || 'Private Group',
          inviteCode: err.inviteCode || code,
        });
        return;
      }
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
      await loadListAndUsers({ silent: true });
    } catch (err) {
      if (!handleLockedApiError(err, () => handleAddExtraMembers(e), { groupId: detail.id, groupName: detail.name })) {
        const msg = err.message || 'Could not add members.';
        setError(msg);
        toast.error(msg);
      }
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
      setLockedGroupMeta(null);
      await loadListAndUsers({ silent: true });
      toast.success(`Deleted group "${groupName}".`);
    } catch (err) {
      if (!handleLockedApiError(err, () => handleDeleteGroup(groupId, groupName), { groupId, groupName })) {
        const msg = err.message || 'Unable to delete group.';
        setError(msg);
        toast.error(msg);
      }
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
      setLockedGroupMeta(null);
      await loadListAndUsers({ silent: true });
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
      await loadListAndUsers({ silent: true });
    } catch (err) {
      if (!handleLockedApiError(err, () => handleCreateTask(e), { groupId: detail.id, groupName: detail.name })) {
        const msg = err.message || 'Could not post task.';
        setError(msg);
        toast.error(msg);
      }
    }
  }

  async function handleToggleTodo(itemId) {
    try {
      await toggleTodoItem(itemId, detail?.id);
      await loadDetail(detail.id, { silent: true });
    } catch (err) {
      if (!handleLockedApiError(err, () => handleToggleTodo(itemId), { groupId: detail?.id, groupName: detail?.name })) {
        const msg = err.message || 'Could not update item.';
        setError(msg);
        toast.error(msg);
      }
    }
  }

  async function handleAddInlineTodo(taskId) {
    const label = (inlineTodoText[taskId] || '').trim();
    if (!label) return;
    try {
      await addTodoItem(taskId, label, detail?.id);
      setInlineTodoText((prev) => ({ ...prev, [taskId]: '' }));
      await loadDetail(detail.id, { silent: true });
      toast.success('Checklist item added.');
    } catch (err) {
      if (!handleLockedApiError(err, () => handleAddInlineTodo(taskId), { groupId: detail?.id, groupName: detail?.name })) {
        const msg = err.message || 'Could not add checklist item.';
        setError(msg);
        toast.error(msg);
      }
    }
  }

  async function handleDeleteTodoItem(itemId) {
    if (!window.confirm('Delete this checklist item?')) return;
    try {
      await deleteTodoItem(itemId, detail?.id);
      await loadDetail(detail.id, { silent: true });
      toast.success('Checklist item deleted.');
    } catch (err) {
      if (!handleLockedApiError(err, () => handleDeleteTodoItem(itemId), { groupId: detail?.id, groupName: detail?.name })) {
        const msg = err.message || 'Could not delete checklist item.';
        setError(msg);
        toast.error(msg);
      }
    }
  }

  async function handleToggleComplete(taskId) {
    try {
      await toggleTaskCompletion(taskId, detail?.id);
      await loadDetail(detail.id, { silent: true });
    } catch (err) {
      if (!handleLockedApiError(err, () => handleToggleComplete(taskId), { groupId: detail?.id, groupName: detail?.name })) {
        const msg = err.message || 'Could not update completion.';
        setError(msg);
        toast.error(msg);
      }
    }
  }

  async function handleDeleteTask(taskId) {
    if (!window.confirm('Delete this task?')) return;
    try {
      await deleteGroupTask(taskId, detail?.id);
      await loadDetail(detail.id, { silent: true });
      await loadListAndUsers({ silent: true });
      toast.success('Task deleted.');
    } catch (err) {
      if (!handleLockedApiError(err, () => handleDeleteTask(taskId), { groupId: detail?.id, groupName: detail?.name })) {
        const msg = err.message || 'Could not delete task.';
        setError(msg);
        toast.error(msg);
      }
    }
  }

  function copyJoinLink() {
    if (!joinUrl) return;
    navigator.clipboard?.writeText(joinUrl);
    setStatusMsg('Join link copied to clipboard.');
    toast.info('Join link copied to clipboard.');
  }

  const activeLockedSummary = lockedGroupMeta
    ? groups.find((g) => g.id === lockedGroupMeta.id) || lockedGroupMeta
    : null;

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
          onClick={() => setShowCreate(true)}
        >
          + Create Group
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

      <div className="groups-layout">
        <aside className="dc-card group-list-card">
          <form onSubmit={handleJoinCode} className="group-join-code-row">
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
            groups.map((g) => {
              const isLocked = Boolean(g.privateGroup && g.locked);
              return (
                <button
                  key={g.id}
                  type="button"
                  className={`group-list-item${selectedGroupId === g.id ? ' active' : ''}`}
                  onClick={() => handleSelectGroupCard(g)}
                >
                  <GroupBanner group={g} variant="compact" />
                  <div className="group-list-item-body">
                    <div className="group-list-item-head">
                      <strong>{g.name}</strong>
                      {isLocked && (
                        <span className="group-list-lock-pill" title="Locked private group">
                          <Lock size={12} />
                          Locked
                        </span>
                      )}
                    </div>
                    {isLocked ? (
                      <small>Private group · Enter code to view</small>
                    ) : (
                      <small>
                        {g.memberCount} members · {g.taskCount} tasks
                        {g.privateGroup ? ' · Private' : ''}
                      </small>
                    )}
                  </div>
                </button>
              );
            })
          ) : (
            <p style={{ fontSize: 13, color: 'var(--text-muted)' }}>
              No groups yet. Create one or join with a code/QR.
            </p>
          )}
        </aside>

        <section className="dc-card group-detail-card" ref={detailSectionRef} id="group-detail-panel">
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
                        aria-label="Upload custom banner"
                        title="Upload custom 3:1 banner (max 2 MB)"
                      >
                        <ImagePlus size={16} />
                        <span className="group-banner-btn-label">Banner</span>
                      </button>
                      {detail.hasCustomBanner && (
                        <button
                          type="button"
                          className="group-banner-action-btn"
                          onClick={handleResetBanner}
                          disabled={bannerBusy}
                          aria-label="Reset banner"
                          title="Reset to auto-generated banner"
                        >
                          <RotateCcw size={16} />
                          <span className="group-banner-btn-label">Reset</span>
                        </button>
                      )}
                    </>
                  ) : null
                }
              />

              <div className="group-detail-head">
                <div className="group-detail-head-text">
                  <h2 style={{ margin: 0 }}>{detail.name}</h2>
                  {detail.description && (
                    <p style={{ margin: '4px 0 0', color: 'var(--text-secondary)', fontSize: 14 }}>
                      {detail.description}
                    </p>
                  )}
                </div>
                <div className="group-actions-bar">
                  {detail.owner && (
                    <button
                      type="button"
                      className="dc-btn-secondary"
                      onClick={() => setShowAddMembers((v) => !v)}
                    >
                      {showAddMembers ? 'Hide Members Picker' : '+ Add Users'}
                    </button>
                  )}
                  {detail.privateGroup && (
                    <button
                      type="button"
                      className="dc-btn-secondary"
                      onClick={handleLockNow}
                    >
                      <Lock size={15} />
                      Lock now
                    </button>
                  )}
                  {detail.owner && (
                    <button
                      type="button"
                      className="dc-btn-secondary"
                      onClick={handleTogglePrivacy}
                    >
                      {detail.privateGroup ? <LockOpen size={15} /> : <Shield size={15} />}
                      {detail.privateGroup ? 'Make Public' : 'Make Private'}
                    </button>
                  )}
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
                <div className="group-invite-main">
                  <span className="dc-eyebrow">INVITE BY LINK OR QR CODE</span>
                  <div style={{ fontSize: 14, marginBottom: 8 }}>
                    Invite Code: <strong>{detail.inviteCode}</strong>
                  </div>
                  <div className="group-join-link-stack">
                    <div
                      className="group-join-link-readonly"
                      role="textbox"
                      aria-readonly="true"
                      tabIndex={0}
                    >
                      {joinUrl}
                    </div>
                    <div>
                      <button type="button" className="dc-btn-secondary" onClick={copyJoinLink}>
                        Copy Link
                      </button>
                    </div>
                  </div>
                  <div style={{ marginTop: 12, fontSize: 12.5, color: 'var(--text-secondary)' }}>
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
                    <QRCodeSVG value={joinUrl} size={108} fgColor="#14252c" bgColor="#ffffff" />
                  </div>
                )}
              </div>

              {showAddMembers && detail.owner && (
                <form onSubmit={handleAddExtraMembers} style={{ marginBottom: 18 }}>
                  <strong style={{ display: 'block', fontSize: 13, marginBottom: 8 }}>
                    Add Registered Users to {detail.name}
                  </strong>
                  <UserPickerList
                    users={nonMembers}
                    selectedIds={extraMemberIds}
                    loading={usersLoading}
                    onToggle={(id) => toggleId(extraMemberIds, setExtraMemberIds, id)}
                    emptyMessage="No other registered users yet. Share the join link or QR code instead."
                  />
                  {nonMembers.length > 0 && (
                    <button type="submit" className="dc-btn-primary" style={{ marginTop: 10 }}>
                      Add Selected
                    </button>
                  )}
                </form>
              )}

              {detail.owner ? (
                <form
                  onSubmit={handleCreateTask}
                  className="group-task-composer"
                >
                  <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: 10 }}>
                    <strong>Post / Assign Task in Group</strong>
                    <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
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

              <h3 style={{ margin: '0 0 12px' }}>Tasks & Classwork ({detail.tasks?.length || 0})</h3>

              {detail.tasks?.length ? (
                detail.tasks.map((task) => {
                  const totalTodos = task.todoItems?.length || 0;
                  const doneTodos = (task.todoItems || []).filter((t) => t.completed).length;

                  return (
                    <article className="group-task-card" key={task.id}>
                      <div className="group-task-top">
                        <div style={{ display: 'flex', gap: 8, alignItems: 'center', flexWrap: 'wrap', minWidth: 0 }}>
                          <span className={`dc-badge ${task.taskType === 'TODO_LIST' ? 'mint' : 'sky'}`}>
                            {task.taskType === 'TODO_LIST' ? 'To-Do List' : 'Assignment'}
                          </span>
                          <span className={`dc-badge ${(task.priority || 'medium').toLowerCase()}`}>
                            {task.priority || 'MEDIUM'}
                          </span>
                          <strong
                            className={task.taskType === 'ASSIGNMENT' && task.completedByMe ? 'dc-strike' : ''}
                            style={{ fontSize: 16.5, overflowWrap: 'anywhere' }}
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
                        <span style={{ overflowWrap: 'anywhere' }}>
                          Posted by {task.createdByName}
                          {task.assignees?.length > 0 &&
                            ` · Assigned to: ${task.assignees.map((a) => a.name).join(', ')}`}
                        </span>
                      </div>

                      {task.description && (
                        <p style={{ margin: '10px 0 6px', fontSize: 14, whiteSpace: 'pre-wrap', overflowWrap: 'anywhere' }}>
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
                                <label style={{ flex: 1, minWidth: 0 }}>
                                  <input
                                    type="checkbox"
                                    checked={item.completed}
                                    onChange={() => handleToggleTodo(item.id)}
                                  />
                                  <span style={{ overflowWrap: 'anywhere' }}>{item.label}</span>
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
                            style={{ display: 'flex', gap: 6, marginTop: 10, minWidth: 0 }}
                          >
                            <input
                              className="dc-input"
                              style={{ flex: 1, minWidth: 0 }}
                              placeholder="Add another checklist item..."
                              value={inlineTodoText[task.id] || ''}
                              onChange={(e) =>
                                setInlineTodoText((prev) => ({
                                  ...prev,
                                  [task.id]: e.target.value,
                                }))
                              }
                            />
                            <button type="submit" className="dc-btn-secondary" style={{ flexShrink: 0 }}>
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
                  No tasks posted yet.
                </p>
              )}
            </>
          ) : activeLockedSummary ? (
            <div className="group-locked-card">
              <div className="group-list-lock-pill">
                <Lock size={14} />
                Private Group Locked
              </div>
              <h2 style={{ margin: '4px 0 0' }}>{activeLockedSummary.name}</h2>
              <p style={{ margin: 0, maxWidth: 420, fontSize: 14, color: 'var(--text-secondary)' }}>
                This is a private group. Enter your login code to view members, tasks, invite links, and group activity.
              </p>
              <button
                type="button"
                className="dc-btn-primary"
                onClick={() =>
                  openUnlockPrompt({
                    mode: 'open',
                    groupId: activeLockedSummary.id,
                    groupName: activeLockedSummary.name,
                    retry: () => loadDetail(activeLockedSummary.id, { silent: false, promptOnLock: true }),
                  })
                }
              >
                <Lock size={15} />
                Enter Login Code
              </button>
            </div>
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

      {/* Create Group Modal / Bottom Sheet */}
      {showCreate && (
        <div
          className="dc-modal-backdrop"
          role="presentation"
          onMouseDown={(e) => {
            if (e.target === e.currentTarget && !creatingGroup) {
              setShowCreate(false);
            }
          }}
        >
          <form
            className="dc-modal-card group-create-modal"
            onSubmit={handleCreateGroup}
            aria-label="Create New Group"
          >
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 14 }}>
              <h3 style={{ margin: 0 }}>Create New Group</h3>
              <button
                type="button"
                className="dc-icon-close"
                aria-label="Close create group modal"
                onClick={() => setShowCreate(false)}
                disabled={creatingGroup}
              >
                <X size={16} />
              </button>
            </div>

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
                  <span>Private group (requires login code)</span>
                </label>
              </div>
              <div>
                <strong style={{ display: 'block', fontSize: 13, marginBottom: 8 }}>
                  Select Registered Users to Add
                </strong>
                <UserPickerList
                  users={allUsers}
                  selectedIds={newMemberIds}
                  loading={usersLoading}
                  onToggle={(id) => toggleId(newMemberIds, setNewMemberIds, id)}
                  emptyMessage="No other registered users yet. Share the join link or QR code instead."
                />
              </div>
              <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8, marginTop: 4 }}>
                <button
                  type="button"
                  className="dc-btn-secondary"
                  onClick={() => setShowCreate(false)}
                  disabled={creatingGroup}
                >
                  Cancel
                </button>
                <button type="submit" className="dc-btn-primary" disabled={creatingGroup}>
                  {creatingGroup ? 'Creating...' : 'Create Group'}
                </button>
              </div>
            </div>
          </form>
        </div>
      )}

      {/* Private Group Unlock Modal */}
      {unlockModal.open && (
        <div
          className="dc-modal-backdrop"
          role="presentation"
          onMouseDown={(e) => {
            if (e.target === e.currentTarget && !unlockModal.loading) {
              setUnlockModal((prev) => ({ ...prev, open: false }));
              pendingRetryRef.current = null;
            }
          }}
        >
          <div
            className="dc-modal-card group-unlock-modal"
            role="dialog"
            aria-modal="true"
            aria-label="Unlock Private Group"
          >
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 10 }}>
              <span className="group-list-lock-pill">
                <Lock size={13} />
                Private Group
              </span>
              <button
                type="button"
                className="dc-icon-close"
                aria-label="Cancel unlock"
                onClick={() => {
                  setUnlockModal((prev) => ({ ...prev, open: false }));
                  pendingRetryRef.current = null;
                }}
                disabled={unlockModal.loading}
              >
                <X size={16} />
              </button>
            </div>

            <h3 style={{ margin: '6px 0 6px' }}>
              {unlockModal.groupName || 'Unlock Private Group'}
            </h3>
            <p style={{ margin: '0 0 14px', fontSize: 13.5, color: 'var(--text-secondary)', lineHeight: 1.5 }}>
              {unlockModal.mode === 'join'
                ? 'This is a private group. Enter your login code to join and view it.'
                : 'This is a private group. Enter your login code to continue.'}
            </p>

            <form onSubmit={handleUnlockSubmit}>
              <label className="app-lock-input-wrap" style={{ marginBottom: 12 }}>
                <input
                  type={showUnlockCode ? 'text' : 'password'}
                  inputMode="numeric"
                  pattern="[0-9]*"
                  autoComplete="one-time-code"
                  maxLength={8}
                  placeholder="Enter 4–8 digit login code"
                  value={unlockCode}
                  onChange={(e) => setUnlockCode(e.target.value.replace(/\D/g, '').slice(0, 8))}
                  autoFocus
                  required
                />
                <button
                  type="button"
                  className="app-lock-toggle"
                  aria-label={showUnlockCode ? 'Hide login code' : 'Show login code'}
                  onClick={() => setShowUnlockCode((v) => !v)}
                >
                  {showUnlockCode ? <EyeIcon /> : <EyeOffIcon />}
                </button>
              </label>

              {unlockModal.error && (
                <div className="app-lock-error" role="alert" style={{ marginBottom: 12 }}>
                  {unlockModal.error}
                </div>
              )}

              <div style={{ display: 'flex', gap: 8, justifyContent: 'flex-end' }}>
                <button
                  type="button"
                  className="dc-btn-secondary"
                  disabled={unlockModal.loading}
                  onClick={() => {
                    setUnlockModal((prev) => ({ ...prev, open: false }));
                    pendingRetryRef.current = null;
                  }}
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  className="dc-btn-primary"
                  disabled={unlockModal.loading || unlockCode.length < 4}
                >
                  {unlockModal.loading
                    ? 'Verifying...'
                    : unlockModal.mode === 'join'
                    ? 'Verify & Join'
                    : 'Unlock Group'}
                </button>
              </div>
            </form>

            <div className="app-lock-forgot" style={{ marginTop: 14 }}>
              <button
                type="button"
                className="app-lock-forgot-btn"
                onClick={() => {
                  logout();
                  navigate('/login', { replace: true });
                }}
              >
                Forgot code? Log out and sign in with password
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Custom Banner Preview Modal */}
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
