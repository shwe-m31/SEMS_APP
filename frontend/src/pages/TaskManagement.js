import React, { useEffect, useMemo, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';
import { useRealtimeRefresh } from '../context/RealtimeContext';
import { taskAPI, workerAPI, branchAPI } from '../services/api';
import AppShell from '../components/AppShell';
import './Dashboard.css';

const TASK_EVENTS = ['TASK_CREATED', 'TASK_ASSIGNED', 'TASK_UPDATED', 'TASK_COMPLETED', 'TASK_OVERDUE'];

const emptyForm = (branchId = '') => ({
  title: '',
  description: '',
  priority: 'MEDIUM',
  status: 'PENDING',
  dueDate: '',
  assignedToId: '',
  branchId,
});

function TaskManagement() {
  const { user } = useAuth();
  const navigate = useNavigate();
  const [tasks, setTasks] = useState([]);
  const [workers, setWorkers] = useState([]);
  const [branches, setBranches] = useState([]);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');
  const [showModal, setShowModal] = useState(false);
  const [editingTask, setEditingTask] = useState(null);
  const [search, setSearch] = useState('');
  const [statusFilter, setStatusFilter] = useState('ALL');
  const [historyTask, setHistoryTask] = useState(null);
  const [historyItems, setHistoryItems] = useState([]);
  const [historyLoading, setHistoryLoading] = useState(false);
  const [formData, setFormData] = useState(emptyForm(user?.branchId ? String(user.branchId) : ''));

  const isManager = user?.role === 'OWNER' || user?.role === 'ADMIN';

  const fetchTasks = async () => {
    try {
      setError('');
      const response = await taskAPI.getAll();
      setTasks(response.data || []);
    } catch (err) {
      setError(err.response?.data?.message || 'Failed to load tasks.');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    fetchTasks();
    if (user?.role === 'OWNER') {
      branchAPI.getAll()
        .then(response => setBranches(response.data || []))
        .catch(() => setBranches([]));
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [user?.role, user?.branchId]);

  useRealtimeRefresh(TASK_EVENTS, () => fetchTasks());

  const loadWorkers = async (branchId) => {
    if (!branchId) {
      setWorkers([]);
      return;
    }
    try {
      const response = await workerAPI.getByBranch(branchId);
      setWorkers(response.data || []);
    } catch (err) {
      setWorkers([]);
    }
  };

  useEffect(() => {
    if (!isManager) return;
    const branchId = formData.branchId || user?.branchId;
    loadWorkers(branchId);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [formData.branchId, user?.branchId, isManager]);

  const handleCreate = () => {
    setEditingTask(null);
    setFormData(emptyForm(user?.branchId ? String(user.branchId) : ''));
    setShowModal(true);
  };

  const handleEdit = (task) => {
    setEditingTask(task);
    setFormData({
      title: task.title,
      description: task.description || '',
      priority: task.priority,
      status: task.status,
      dueDate: task.dueDate || '',
      assignedToId: task.assignedTo?.id || '',
      branchId: String(task.branch?.id || user?.branchId || ''),
    });
    setShowModal(true);
  };

  const handleDelete = async (taskId) => {
    if (!window.confirm('Delete this task? This cannot be undone.')) return;
    try {
      await taskAPI.delete(taskId);
      fetchTasks();
    } catch (err) {
      alert(err.response?.data?.message || 'Failed to delete task.');
    }
  };

  const handleWorkerAction = async (task, action) => {
    try {
      if (action === 'start') {
        await taskAPI.accept(task.id);
      } else if (action === 'complete') {
        const notes = window.prompt('Completion notes (optional):', '');
        if (notes === null) return;
        await taskAPI.complete(task.id, { completionNotes: notes });
      } else if (action === 'progress') {
        const value = window.prompt('Progress percentage (0-100):', String(task.progress ?? 25));
        if (value === null) return;
        await taskAPI.updateProgress(task.id, { progress: Number(value), note: 'Progress updated by worker' });
      }
      fetchTasks();
    } catch (err) {
      alert(err.response?.data?.message || 'Unable to update the task.');
    }
  };

  const handleViewHistory = async (task) => {
    setHistoryTask(task);
    setHistoryItems([]);
    setHistoryLoading(true);
    try {
      const response = await taskAPI.getHistory(task.id);
      setHistoryItems(response.data || []);
    } catch (err) {
      alert(err.response?.data?.message || 'Unable to load task history.');
    } finally {
      setHistoryLoading(false);
    }
  };

  const handleStatusUpdate = async (task, newStatus) => {
    try {
      await taskAPI.update(task.id, { ...task, status: newStatus });
      fetchTasks();
    } catch (err) {
      alert(err.response?.data?.message || 'Failed to update task status.');
    }
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    setSaving(true);
    try {
      const taskData = {
        title: formData.title,
        description: formData.description,
        priority: formData.priority,
        status: formData.status,
        dueDate: formData.dueDate || null,
        branchId: Number(formData.branchId),
        assignedToId: formData.assignedToId ? Number(formData.assignedToId) : null,
      };
      if (!taskData.branchId) {
        throw new Error('Select a branch for this task.');
      }
      if (editingTask) {
        await taskAPI.update(editingTask.id, taskData);
      } else {
        await taskAPI.create(taskData);
      }
      setShowModal(false);
      fetchTasks();
    } catch (err) {
      alert(err.response?.data?.message || err.message || 'Failed to save task.');
    } finally {
      setSaving(false);
    }
  };

  const handleInputChange = (e) => {
    const { name, value } = e.target;
    setFormData(prev => ({ ...prev, [name]: value }));
  };

  const filteredTasks = useMemo(() => {
    const needle = search.trim().toLowerCase();
    return tasks.filter(task => {
      const matchesStatus = statusFilter === 'ALL' || task.status === statusFilter;
      const matchesSearch = !needle
        || String(task.title || '').toLowerCase().includes(needle)
        || String(task.assignedTo?.user?.name || '').toLowerCase().includes(needle);
      return matchesStatus && matchesSearch;
    });
  }, [tasks, search, statusFilter]);

  const getPriorityColor = (priority) => {
    switch (priority) {
      case 'URGENT': return 'urgent';
      case 'HIGH': return 'high';
      case 'MEDIUM': return 'medium';
      case 'LOW': return 'low';
      default: return '';
    }
  };

  const getStatusColor = (status) => {
    switch (status) {
      case 'COMPLETED': return 'completed';
      case 'IN_PROGRESS': return 'in-progress';
      case 'OVERDUE': return 'overdue';
      default: return 'pending';
    }
  };

  if (loading) {
    return (
      <AppShell pageTitle="Task Operations">
        <div className="loading">Loading tasks...</div>
      </AppShell>
    );
  }

  const dashboardPath = user?.role === 'OWNER' ? '/owner-dashboard'
    : user?.role === 'ADMIN' ? '/admin-dashboard' : '/worker-dashboard';

  return (
    <AppShell pageTitle="Task Operations">
      <div className="dashboard-header">
        <div>
          <h2>Task Management</h2>
          <p className="page-lead" style={{ margin: '4px 0 0 0' }}>
            {isManager
              ? 'Assign work, track progress and review completion. Workers see new tasks immediately.'
              : 'Your assigned duties. Update progress and completion notes as you work.'}
          </p>
        </div>
        <div style={{ display: 'flex', gap: 8 }}>
          <button onClick={() => navigate(dashboardPath)} className="btn btn-secondary">Back to Dashboard</button>
          {isManager && <button onClick={handleCreate} className="btn btn-primary">+ Create Task</button>}
        </div>
      </div>

      {error && <div className="empty-state"><p style={{ color: 'var(--danger)' }}>{error}</p></div>}

      <div className="filter-section">
        <div className="filter-group">
          <label>Search:</label>
          <input value={search} onChange={(e) => setSearch(e.target.value)} placeholder="Task or worker" />
        </div>
        <div className="filter-group">
          <label>Status:</label>
          <select value={statusFilter} onChange={(e) => setStatusFilter(e.target.value)}>
            <option value="ALL">All statuses ({tasks.length})</option>
            <option value="PENDING">Pending</option>
            <option value="IN_PROGRESS">In progress</option>
            <option value="COMPLETED">Completed</option>
            <option value="OVERDUE">Overdue</option>
          </select>
        </div>
        <button onClick={fetchTasks} className="btn btn-secondary">Refresh</button>
      </div>

      {filteredTasks.length === 0 ? (
        <div className="empty-state">
          <p>{tasks.length === 0 ? 'No tasks have been created yet.' : 'No tasks match the current filters.'}</p>
        </div>
      ) : (
        <div className="table-container">
          <table className="data-table">
            <thead>
              <tr>
                <th>Task</th>
                <th>Branch</th>
                <th>Priority</th>
                <th>Progress</th>
                <th>Status</th>
                <th>Assigned To</th>
                <th>Due Date</th>
                <th>Actions</th>
              </tr>
            </thead>
            <tbody>
              {filteredTasks.map(task => (
                <tr key={task.id}>
                  <td style={{ maxWidth: 260 }}>
                    <strong>{task.title}</strong>
                    {task.description && (
                      <div style={{ fontSize: 11, color: 'var(--text-secondary)', marginTop: 2 }}>
                        {task.description.length > 90 ? `${task.description.slice(0, 90)}...` : task.description}
                      </div>
                    )}
                    {task.completionNotes && (
                      <div style={{ fontSize: 11, color: 'var(--success)', marginTop: 2 }}>
                        Note: {task.completionNotes}
                      </div>
                    )}
                  </td>
                  <td>{task.branch?.name || '—'}</td>
                  <td><span className={`priority-badge ${getPriorityColor(task.priority)}`}>{task.priority}</span></td>
                  <td>
                    <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
                      <div style={{ width: 60, height: 6, background: 'var(--bg-secondary)', borderRadius: 3 }}>
                        <div style={{ width: `${Math.min(100, task.progress || 0)}%`, height: '100%', background: 'var(--accent-blue)', borderRadius: 3 }} />
                      </div>
                      <span style={{ fontSize: 11 }}>{task.progress || 0}%</span>
                    </div>
                  </td>
                  <td><span className={`status-badge ${getStatusColor(task.status)}`}>{task.status}</span></td>
                  <td>{task.assignedTo?.user?.name || 'Unassigned'}</td>
                  <td>{task.dueDate || '—'}</td>
                  <td>
                    {user?.role === 'WORKER' ? (
                      <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap' }}>
                        {(task.status === 'PENDING' || task.status === 'OVERDUE') && (
                          <button onClick={() => handleWorkerAction(task, 'start')} className="btn btn-sm btn-primary">Start</button>
                        )}
                        {task.status === 'IN_PROGRESS' && (
                          <>
                            <button onClick={() => handleWorkerAction(task, 'progress')} className="btn btn-sm btn-secondary">Progress</button>
                            <button onClick={() => handleWorkerAction(task, 'complete')} className="btn btn-sm btn-primary">Complete</button>
                          </>
                        )}
                        {task.status === 'COMPLETED' && <span style={{ fontSize: 12, color: 'var(--success)' }}>Done</span>}
                      </div>
                    ) : (
                      <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap' }}>
                        <button onClick={() => handleEdit(task)} className="btn btn-sm btn-secondary">Edit</button>
                        {task.status !== 'COMPLETED' && (
                          <button onClick={() => handleStatusUpdate(task, 'COMPLETED')} className="btn btn-sm btn-primary">Complete</button>
                        )}
                        <button onClick={() => handleDelete(task.id)} className="btn btn-sm btn-danger">Delete</button>
                      </div>
                    )}
                    <button onClick={() => handleViewHistory(task)} className="btn btn-sm btn-secondary" style={{ marginTop: 4 }}>History</button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {historyTask && (
        <div className="modal" onClick={() => setHistoryTask(null)}>
          <div className="modal-content" onClick={e => e.stopPropagation()}>
            <div className="modal-header">
              <h3>Task History — {historyTask.title}</h3>
              <button onClick={() => setHistoryTask(null)} className="close-button">&times;</button>
            </div>
            {historyLoading ? (
              <div className="loading">Loading history...</div>
            ) : historyItems.length === 0 ? (
              <div className="empty-state"><p>No status changes recorded yet.</p></div>
            ) : (
              <div className="table-container">
                <table className="data-table">
                  <thead><tr><th>When</th><th>From</th><th>To</th><th>By (user)</th><th>Note</th></tr></thead>
                  <tbody>
                    {historyItems.map(item => (
                      <tr key={item.id}>
                        <td>{item.createdAt ? new Date(item.createdAt).toLocaleString() : '—'}</td>
                        <td>{item.fromStatus || '—'}</td>
                        <td>{item.toStatus}</td>
                        <td>{item.changedBy ?? 'System'}</td>
                        <td>{item.note || '—'}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </div>
        </div>
      )}

      {showModal && isManager && (
        <div className="modal">
          <div className="modal-content">
            <div className="modal-header">
              <h3>{editingTask ? 'Edit Task' : 'Create Task'}</h3>
              <button onClick={() => setShowModal(false)} className="close-button">&times;</button>
            </div>
            <form onSubmit={handleSubmit}>
              <div className="form-group">
                <label>Title *</label>
                <input type="text" name="title" value={formData.title} onChange={handleInputChange} required />
              </div>
              <div className="form-group">
                <label>Description</label>
                <textarea name="description" value={formData.description} onChange={handleInputChange} rows="3" />
              </div>
              <div className="form-group">
                <label>Priority *</label>
                <select name="priority" value={formData.priority} onChange={handleInputChange} required>
                  <option value="LOW">Low</option>
                  <option value="MEDIUM">Medium</option>
                  <option value="HIGH">High</option>
                  <option value="URGENT">Urgent</option>
                </select>
              </div>
              <div className="form-group">
                <label>Status</label>
                <select name="status" value={formData.status} onChange={handleInputChange}>
                  <option value="PENDING">Pending</option>
                  <option value="IN_PROGRESS">In Progress</option>
                  <option value="COMPLETED">Completed</option>
                </select>
              </div>
              <div className="form-group">
                <label>Due Date</label>
                <input type="date" name="dueDate" value={formData.dueDate} onChange={handleInputChange} />
              </div>
              {user?.role === 'OWNER' && (
                <div className="form-group">
                  <label>Branch *</label>
                  <select name="branchId" value={formData.branchId} onChange={handleInputChange} required>
                    <option value="">Select branch</option>
                    {branches.map(branch => (
                      <option key={branch.id} value={branch.id}>{branch.name}</option>
                    ))}
                  </select>
                </div>
              )}
              <div className="form-group">
                <label>Assign To Worker</label>
                <select name="assignedToId" value={formData.assignedToId} onChange={handleInputChange}>
                  <option value="">Unassigned</option>
                  {workers.map(worker => (
                    <option key={worker.id} value={worker.id}>
                      {worker.user?.name} - {worker.designationLabel || worker.designation}
                    </option>
                  ))}
                </select>
                {workers.length === 0 && (
                  <small style={{ color: 'var(--text-muted)', fontSize: 11 }}>No active workers found for this branch.</small>
                )}
              </div>
              <div className="form-actions">
                <button type="button" onClick={() => setShowModal(false)} className="btn btn-secondary">Cancel</button>
                <button type="submit" className="btn btn-primary" disabled={saving}>
                  {saving ? 'Saving...' : editingTask ? 'Update Task' : 'Create Task'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </AppShell>
  );
}

export default TaskManagement;
