import React, { useCallback, useEffect, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import {
  Bar,
  BarChart,
  CartesianGrid,
  Legend,
  Line,
  LineChart,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts';
import { useAuth } from '../context/AuthContext';
import { useRealtimeRefresh } from '../context/RealtimeContext';
import { dashboardAPI, adminAPI } from '../services/api';
import AppShell from '../components/AppShell';
import './Dashboard.css';

const today = () => new Date().toISOString().split('T')[0];
const daysAgo = (days) => {
  const date = new Date();
  date.setDate(date.getDate() - days);
  return date.toISOString().split('T')[0];
};
const money = (value) => `₹${Number(value || 0).toLocaleString('en-IN', { maximumFractionDigits: 0 })}`;

const OWNER_DASHBOARD_EVENTS = [
  'SALE_CREATED',
  'TASK_ASSIGNED',
  'TASK_COMPLETED',
  'TASK_UPDATED',
  'TASK_OVERDUE',
  'INVENTORY_UPDATED',
  'ATTENDANCE_UPDATED',
];

function OwnerDashboard() {
  const { user } = useAuth();
  const navigate = useNavigate();
  const [dashboardData, setDashboardData] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [from, setFrom] = useState(daysAgo(29));
  const [to, setTo] = useState(today());
  const [branchFilter, setBranchFilter] = useState('');
  const [resetModalData, setResetModalData] = useState(null);
  const [resettingId, setResettingId] = useState(null);

  const fetchDashboardData = useCallback(async () => {
    try {
      setError('');
      const response = await dashboardAPI.getOwnerDashboard({
        branchId: branchFilter || undefined,
        from,
        to,
      });
      setDashboardData(response.data);
    } catch (err) {
      setError(err.response?.data?.message || 'Unable to load the executive dashboard.');
    } finally {
      setLoading(false);
    }
  }, [branchFilter, from, to]);

  useEffect(() => {
    fetchDashboardData();
  }, [fetchDashboardData]);

  useRealtimeRefresh(OWNER_DASHBOARD_EVENTS, fetchDashboardData);

  const handleResetAdminPassword = async (adminId, adminName, branchName) => {
    if (!window.confirm(`Generate a new temporary password for ${adminName || 'this admin'} (${branchName || 'Branch'})?`)) {
      return;
    }
    setResettingId(adminId);
    try {
      const response = await adminAPI.resetPassword(adminId);
      setResetModalData({
        adminName: adminName || response.data.name,
        branchName: branchName || 'Assigned Branch',
        username: response.data.username,
        temporaryPassword: response.data.temporaryPassword,
      });
      fetchDashboardData();
    } catch (err) {
      alert('Failed to reset admin password: ' + (err.response?.data?.message || err.message));
    } finally {
      setResettingId(null);
    }
  };

  if (loading) {
    return (
      <AppShell pageTitle="Executive Headquarters">
        <div className="loading">Loading enterprise telemetry...</div>
      </AppShell>
    );
  }

  const isShop = Boolean(dashboardData?.isShop);
  const branches = dashboardData?.branches || [];
  const admins = dashboardData?.admins || [];
  const topSelling = dashboardData?.topSellingItems || [];
  const trend = dashboardData?.revenueTrend || [];
  const branchPerformance = dashboardData?.branchPerformance || [];

  return (
    <AppShell pageTitle="Executive Headquarters">
      <div className="dashboard-header">
        <div>
          <h2>{dashboardData?.organization?.name || 'Enterprise Headquarters'}</h2>
          <p className="subtitle">
            Owner: <strong>{dashboardData?.ownerName || user?.name}</strong> · {dashboardData?.organization?.category} / {dashboardData?.organization?.subCategory}
          </p>
        </div>
        <div className="header-actions-group">
          <button onClick={() => navigate('/branches')} className="btn btn-primary">+ Manage Branches</button>
        </div>
      </div>

      <div className="filter-section">
        <div className="filter-group">
          <label htmlFor="owner-from-date">From</label>
          <input id="owner-from-date" type="date" value={from} max={to} onChange={(e) => setFrom(e.target.value)} />
        </div>
        <div className="filter-group">
          <label htmlFor="owner-to-date">To</label>
          <input id="owner-to-date" type="date" value={to} min={from} max={today()} onChange={(e) => setTo(e.target.value)} />
        </div>
        <div className="filter-group">
          <label htmlFor="owner-branch-filter">Branch</label>
          <select id="owner-branch-filter" value={branchFilter} onChange={(e) => setBranchFilter(e.target.value)}>
            <option value="">All branches</option>
            {branches.map(branch => (
              <option key={branch.id} value={branch.id}>{branch.name}</option>
            ))}
          </select>
        </div>
        <div className="filter-actions">
          <button onClick={fetchDashboardData} className="btn btn-secondary">Refresh</button>
        </div>
      </div>

      {error && <div className="empty-state"><p style={{ color: 'var(--danger)' }}>{error}</p></div>}

      <div className="kpi-grid">
        <div className="kpi-card kpi-primary">
          <div className="kpi-content">
            <h3>Total Revenue</h3>
            <p className="kpi-value">{money(dashboardData?.totalRevenue)}</p>
            <span className="kpi-meta-sub">
              {dashboardData?.period?.from} to {dashboardData?.period?.to} · {dashboardData?.totalBills || 0} bills
            </span>
          </div>
        </div>
        <div className="kpi-card">
          <div className="kpi-content">
            <h3>Total Expenses</h3>
            <p className="kpi-value" style={{ color: '#d97706' }}>{money(dashboardData?.totalExpenses)}</p>
            <span className="kpi-meta-sub">Recorded operating costs in period</span>
          </div>
        </div>
        <div className="kpi-card">
          <div className="kpi-content">
            <h3>Estimated Gross Profit</h3>
            <p className="kpi-value" style={{ color: Number(dashboardData?.estimatedGrossProfit) >= 0 ? '#059669' : 'var(--danger)' }}>
              {money(dashboardData?.estimatedGrossProfit)}
            </p>
            <span className="kpi-meta-sub">Margin {Number(dashboardData?.marginPercent || 0).toFixed(1)}%</span>
          </div>
        </div>
        <div className="kpi-card">
          <div className="kpi-content">
            <h3>Today's Revenue</h3>
            <p className="kpi-value">{money(dashboardData?.todaySales)}</p>
            <span className="kpi-meta-sub">{dashboardData?.todayBills || 0} bills · expenses {money(dashboardData?.todayExpenses)}</span>
          </div>
        </div>
        <div className="kpi-card">
          <div className="kpi-content">
            <h3>Operating Branches</h3>
            <p className="kpi-value">{dashboardData?.totalBranches || 0}</p>
            <span className="kpi-meta-sub">{dashboardData?.totalEmployees || 0} employees · {dashboardData?.totalAdmins || 0} admins</span>
          </div>
        </div>
        <div className="kpi-card">
          <div className="kpi-content">
            <h3>Low-Stock Items</h3>
            <p className="kpi-value" style={{ color: Number(dashboardData?.lowStockCount) > 0 ? 'var(--danger)' : undefined }}>
              {dashboardData?.lowStockCount || 0}
            </p>
            <span className="kpi-meta-sub">{dashboardData?.criticalStockCount || 0} critical · {dashboardData?.totalInventory || 0} tracked items</span>
          </div>
        </div>
        <div className="kpi-card">
          <div className="kpi-content">
            <h3>Pending Tasks</h3>
            <p className="kpi-value">{dashboardData?.pendingTasks || 0}</p>
            <span className="kpi-meta-sub">{dashboardData?.overdueTasks || 0} overdue · {dashboardData?.completedTasks || 0} completed</span>
          </div>
        </div>
        <div className="kpi-card">
          <div className="kpi-content">
            <h3>Total Sales Records</h3>
            <p className="kpi-value">{dashboardData?.totalSales || 0}</p>
            <span className="kpi-meta-sub">Average bill {money(dashboardData?.averageBillValue)}</span>
          </div>
        </div>
      </div>

      <div className="section" style={{ marginTop: '24px' }}>
        <h3>Revenue &amp; Expense Trend</h3>
        <div style={{ height: 280, marginTop: 10 }}>
          <ResponsiveContainer width="100%" height="100%">
            <LineChart data={trend}>
              <CartesianGrid strokeDasharray="3 3" stroke="var(--border-subtle)" />
              <XAxis dataKey="date" tick={{ fontSize: 10 }} interval="preserveStartEnd" />
              <YAxis tick={{ fontSize: 10 }} />
              <Tooltip formatter={(value) => money(value)} />
              <Legend />
              <Line type="monotone" dataKey="revenue" name="Revenue" stroke="#70152F" strokeWidth={2} dot={false} />
              <Line type="monotone" dataKey="expenses" name="Expenses" stroke="#D97706" strokeWidth={2} dot={false} />
            </LineChart>
          </ResponsiveContainer>
        </div>
      </div>

      <div className="section" style={{ marginTop: '24px' }}>
        <h3>Branch Performance</h3>
        {branchPerformance.length === 0 ? (
          <div className="empty-state"><p>No branches are registered yet.</p></div>
        ) : (
          <>
            <div style={{ height: 220, marginBottom: 16 }}>
              <ResponsiveContainer width="100%" height="100%">
                <BarChart data={branchPerformance}>
                  <CartesianGrid strokeDasharray="3 3" stroke="var(--border-subtle)" />
                  <XAxis dataKey="branchName" tick={{ fontSize: 10 }} />
                  <YAxis tick={{ fontSize: 10 }} />
                  <Tooltip formatter={(value) => money(value)} />
                  <Legend />
                  <Bar dataKey="revenue" name="Revenue" fill="#70152F" />
                  <Bar dataKey="expenses" name="Expenses" fill="#94A3B8" />
                  <Bar dataKey="profit" name="Estimated profit" fill="#059669" />
                </BarChart>
              </ResponsiveContainer>
            </div>
            <div className="table-container">
              <table className="data-table">
                <thead>
                  <tr><th>Branch</th><th>Revenue</th><th>Expenses</th><th>Estimated Profit</th><th>Bills</th><th>Workers</th><th>Low Stock</th></tr>
                </thead>
                <tbody>
                  {branchPerformance.map(row => (
                    <tr key={row.branchId}>
                      <td><strong>{row.branchName}</strong></td>
                      <td>{money(row.revenue)}</td>
                      <td>{money(row.expenses)}</td>
                      <td style={{ color: Number(row.profit) >= 0 ? '#059669' : 'var(--danger)' }}>{money(row.profit)}</td>
                      <td>{row.bills}</td>
                      <td>{row.workers}</td>
                      <td>{row.lowStock}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </>
        )}
      </div>

      <div className="section" style={{ marginTop: '24px' }}>
        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(min(100%, 300px), 1fr))', gap: 18 }}>
          <div>
            <h3>Operational Alerts</h3>
            {(dashboardData?.operationalAlerts || []).length === 0 ? (
              <div className="empty-state"><p>No critical operational alerts right now.</p></div>
            ) : (
              <div style={{ display: 'grid', gap: 8 }}>
                {dashboardData.operationalAlerts.map((alert, index) => (
                  <div key={index} style={{ border: '1px solid var(--border-subtle)', borderLeft: `3px solid ${alert.severity === 'CRITICAL' ? 'var(--danger)' : '#D97706'}`, borderRadius: 4, padding: 10, fontSize: 13 }}>
                    <strong>{alert.type}</strong> · {alert.branchName}
                    <div style={{ color: 'var(--text-secondary)', marginTop: 2 }}>{alert.message}</div>
                  </div>
                ))}
              </div>
            )}
          </div>
          <div>
            <h3>Inventory Summary</h3>
            <div className="summary-cards" style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(min(100%, 110px), 1fr))', gap: 10 }}>
              <div className="summary-card"><h4>Items</h4><p className="summary-value">{dashboardData?.inventorySummary?.items ?? 0}</p></div>
              <div className="summary-card"><h4>Low stock</h4><p className="summary-value">{dashboardData?.inventorySummary?.lowStock ?? 0}</p></div>
              <div className="summary-card"><h4>Critical</h4><p className="summary-value">{dashboardData?.inventorySummary?.critical ?? 0}</p></div>
              <div className="summary-card"><h4>Stock value</h4><p className="summary-value">{money(dashboardData?.inventorySummary?.stockValue)}</p></div>
            </div>
            <h3 style={{ marginTop: 18 }}>Attendance Today</h3>
            <div className="summary-cards" style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(min(100%, 95px), 1fr))', gap: 10 }}>
              <div className="summary-card"><h4>Present</h4><p className="summary-value">{dashboardData?.attendanceSummary?.present ?? 0}</p></div>
              <div className="summary-card"><h4>Late</h4><p className="summary-value">{dashboardData?.attendanceSummary?.late ?? 0}</p></div>
              <div className="summary-card"><h4>Absent</h4><p className="summary-value">{dashboardData?.attendanceSummary?.absent ?? 0}</p></div>
            </div>
          </div>
        </div>
      </div>

      <div className="section" style={{ marginTop: '24px' }}>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '14px' }}>
          <h3>{isShop ? 'Top-Selling Products' : 'Top-Selling Dishes'}</h3>
          <span style={{ fontSize: 12, color: 'var(--text-secondary)' }}>Ranked by units sold in the selected period</span>
        </div>
        {topSelling.length === 0 ? (
          <div className="empty-state"><p>No sales recorded in this period yet.</p></div>
        ) : (
          <div className="table-container">
            <table className="data-table">
              <thead>
                <tr><th>Rank</th><th>{isShop ? 'Product' : 'Dish'}</th><th>Units sold</th><th>Revenue</th></tr>
              </thead>
              <tbody>
                {topSelling.map((item, index) => (
                  <tr key={`${item.name}-${index}`}>
                    <td><span className="code-pill">#{index + 1}</span></td>
                    <td><strong>{item.name}</strong></td>
                    <td>{Number(item.count || 0)}</td>
                    <td>{money(item.revenue)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      <div className="section" style={{ marginTop: '24px' }}>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '16px' }}>
          <div>
            <h3>Branch Administrators</h3>
            <span style={{ fontSize: '13px', color: 'var(--text-secondary)' }}>
              Accounts are never displayed with passwords. Reset issues a one-time temporary credential.
            </span>
          </div>
          <button onClick={() => navigate('/admins')} className="btn btn-secondary btn-sm">Manage Admins</button>
        </div>
        {admins.length === 0 ? (
          <div className="empty-state"><p>No branch administrators registered yet.</p></div>
        ) : (
          <div className="table-container">
            <table className="data-table">
              <thead>
                <tr><th>Admin</th><th>Username</th><th>Email</th><th>Branch</th><th>Designation</th><th>Status</th><th>Action</th></tr>
              </thead>
              <tbody>
                {admins.map(admin => (
                  <tr key={admin.id}>
                    <td><strong>{admin.name}</strong></td>
                    <td><span className="code-pill">{admin.username || '—'}</span></td>
                    <td>{admin.email}</td>
                    <td>
                      <strong>{admin.branchName}</strong>
                      <div style={{ fontSize: 11 }}><span className="code-pill">{admin.branchCode}</span></div>
                    </td>
                    <td>{admin.designation || 'Branch Admin'}</td>
                    <td>
                      <span className={`status-badge ${admin.mustChangePassword ? 'pending' : 'active'}`}>
                        {admin.mustChangePassword ? 'First login pending' : 'Active'}
                      </span>
                    </td>
                    <td>
                      <button
                        type="button"
                        onClick={() => handleResetAdminPassword(admin.id, admin.name, admin.branchName)}
                        disabled={resettingId === admin.id}
                        className="btn btn-sm btn-secondary"
                      >
                        {resettingId === admin.id ? 'Resetting...' : 'Reset Password'}
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      <div className="section" style={{ marginTop: '24px' }}>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '16px' }}>
          <h3>Branches</h3>
          <button onClick={() => navigate('/branches')} className="btn btn-secondary btn-sm">View All Branches</button>
        </div>
        {branches.length === 0 ? (
          <div className="empty-state"><p>No operating branches registered yet.</p></div>
        ) : (
          <div className="table-container">
            <table className="data-table">
              <thead>
                <tr><th>Code</th><th>Branch</th><th>Location</th><th>Admin</th><th>{isShop ? 'Today Bills' : 'Today Orders'}</th><th>Low Stock</th><th>Staff Present</th><th>Category</th></tr>
              </thead>
              <tbody>
                {branches.map(branch => (
                  <tr key={branch.id}>
                    <td><span className="code-pill">{branch.branchCode || '—'}</span></td>
                    <td><strong>{branch.name}</strong></td>
                    <td>{branch.city ? `${branch.city}, ${branch.state}` : (branch.location || '—')}</td>
                    <td>
                      {branch.admin ? (
                        <>
                          <div style={{ fontWeight: 600 }}>{branch.admin.name}</div>
                          <div style={{ fontSize: 11, color: 'var(--text-muted)' }}>{branch.admin.email}</div>
                        </>
                      ) : (
                        <span style={{ color: 'var(--text-muted)', fontStyle: 'italic' }}>Unassigned</span>
                      )}
                    </td>
                    <td><strong>{isShop ? (branch.todayBills || 0) : (branch.todayOrders || 0)}</strong></td>
                    <td style={{ color: Number(branch.lowStockCount) > 0 ? 'var(--danger)' : undefined, fontWeight: 600 }}>
                      {branch.lowStockCount || 0}
                    </td>
                    <td>{branch.presentCount || 0} on shift</td>
                    <td>{branch.category || '—'}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      <div className="section" style={{ marginTop: '24px' }}>
        <h3>Executive Quick Access</h3>
        <div className="action-grid">
          <button onClick={() => navigate('/ai-insights')} className="action-card"><span>AI Business Insights</span></button>
          <button onClick={() => navigate('/reports')} className="action-card"><span>Reports &amp; Exports</span></button>
          <button onClick={() => navigate('/tasks')} className="action-card"><span>Task Oversight</span></button>
          <button onClick={() => navigate('/inventory')} className="action-card"><span>Inventory Control</span></button>
          <button onClick={() => navigate('/settings')} className="action-card"><span>Settings</span></button>
        </div>
      </div>

      {resetModalData && (
        <div className="modal" onClick={() => setResetModalData(null)}>
          <div className="modal-content" style={{ maxWidth: '480px' }} onClick={e => e.stopPropagation()}>
            <div className="modal-header">
              <h3>Admin Password Reset</h3>
              <button className="close-button" onClick={() => setResetModalData(null)}>x</button>
            </div>
            <p style={{ fontSize: '13px', color: 'var(--text-secondary)' }}>
              Share this one-time credential with <strong>{resetModalData.adminName}</strong> ({resetModalData.branchName}). It is shown only once.
            </p>
            <div style={{ background: 'var(--bg-secondary)', padding: 14, borderRadius: 6, border: '1px solid var(--border-subtle)', margin: '12px 0' }}>
              <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: 10 }}>
                <span style={{ fontSize: 12, color: 'var(--text-muted)' }}>Username</span>
                <code>{resetModalData.username}</code>
              </div>
              <div style={{ display: 'flex', justifyContent: 'space-between' }}>
                <span style={{ fontSize: 12, color: 'var(--text-muted)' }}>Temporary password</span>
                <code>{resetModalData.temporaryPassword}</code>
              </div>
            </div>
            <div style={{ fontSize: 12, color: 'var(--warning)' }}>
              The administrator must change this password at first login.
            </div>
            <div style={{ display: 'flex', justifyContent: 'flex-end', marginTop: 16 }}>
              <button onClick={() => setResetModalData(null)} className="btn btn-primary">Done</button>
            </div>
          </div>
        </div>
      )}
    </AppShell>
  );
}

export default OwnerDashboard;
