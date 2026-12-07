import React, { useState, useEffect } from 'react';
import { useNavigate } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';
import { useRealtimeRefresh } from '../context/RealtimeContext';
import { dashboardAPI } from '../services/api';
import AppShell from '../components/AppShell';
import './Dashboard.css';

const DASHBOARD_EVENTS = [
  'SALE_CREATED',
  'TASK_ASSIGNED',
  'TASK_COMPLETED',
  'TASK_UPDATED',
  'TASK_OVERDUE',
  'INVENTORY_UPDATED',
  'ATTENDANCE_UPDATED',
  'LOGISTICS_UPDATED',
];

function AdminDashboard() {
  const { user } = useAuth();
  const navigate = useNavigate();
  const [dashboardData, setDashboardData] = useState(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    fetchDashboardData();
  }, [user?.branchId]);

  useRealtimeRefresh(DASHBOARD_EVENTS, () => fetchDashboardData());

  const fetchDashboardData = async () => {
    try {
      const response = await dashboardAPI.getAdminDashboard();
      setDashboardData(response.data);
    } catch (error) {
      console.error('Error fetching admin dashboard data:', error);
    } finally {
      setLoading(false);
    }
  };

  if (loading) {
    return (
      <AppShell pageTitle="Branch Operations">
        <div className="loading">Loading branch operations telemetry...</div>
      </AppShell>
    );
  }

  const branch = dashboardData?.branch;
  const isShop = Boolean(dashboardData?.isShop || branch?.category === 'SHOPS' || user?.category === 'SHOPS');
  const recentOrders = dashboardData?.recentOrders || [];
  const recentIssues = dashboardData?.recentIssues || [];

  return (
    <AppShell pageTitle="Branch Operations Console">
      <div className="dashboard-header">
        <div>
          <h2>Branch Command Center</h2>
          {branch ? (
            <p className="subtitle">
              Unit: <strong>{branch.name}</strong> • Code: <strong>{branch.branchCode || 'N/A'}</strong> • Region: <strong>{branch.city ? `${branch.city}, ${branch.state}` : (branch.location || 'N/A')}</strong>
            </p>
          ) : (
            <p className="subtitle">Operational Facility Lead</p>
          )}
        </div>
        <div style={{ display: 'flex', gap: '10px' }}>
          <button onClick={fetchDashboardData} className="btn btn-secondary">
            Refresh Telemetry
          </button>
          <button onClick={() => navigate('/workers')} className="btn btn-primary">
            + Manage Workers
          </button>
        </div>
      </div>

      {/* Core Operational KPIs */}
      <div className="kpi-grid">
        <div className="kpi-card kpi-primary">
          <div className="kpi-content">
            <h3>Today's Branch Revenue</h3>
            <p className="kpi-value">₹{dashboardData?.todaySales ? Number(dashboardData.todaySales).toLocaleString() : '0'}</p>
            <span className="kpi-meta-sub">Direct register transactions today</span>
          </div>
        </div>

        <div className="kpi-card">
          <div className="kpi-content">
            <h3>Enrolled Workers</h3>
            <p className="kpi-value">{dashboardData?.workerCount || 0}</p>
            <span className="kpi-meta-sub">Active staff members</span>
          </div>
        </div>

        <div className="kpi-card">
          <div className="kpi-content">
            <h3>Attendance Today</h3>
            <p className="kpi-value">
              {dashboardData?.attendanceToday || 0}
              <span style={{ fontSize: '13px', fontWeight: 400, color: 'var(--text-secondary)', marginLeft: '6px' }}>
                / {dashboardData?.workerCount || 0} present
              </span>
            </p>
            <span className="kpi-meta-sub">
              {dashboardData?.workersAbsent || 0} staff absent
            </span>
          </div>
        </div>

        <div className="kpi-card">
          <div className="kpi-content">
            <h3>Stock Health</h3>
            <p className="kpi-value">
              {dashboardData?.lowStockCount || 0}
              <span style={{ fontSize: '13px', fontWeight: 400, color: 'var(--danger)', marginLeft: '6px' }}>
                low stock
              </span>
            </p>
            <span className="kpi-meta-sub">{dashboardData?.currentStock || 0} total tracked items</span>
          </div>
        </div>

        <div className="kpi-card">
          <div className="kpi-content">
            <h3>Pending Tasks</h3>
            <p className="kpi-value">{dashboardData?.pendingTasks || 0}</p>
            <span className="kpi-meta-sub">Assigned duties unresolved</span>
          </div>
        </div>

        <div className="kpi-card">
          <div className="kpi-content">
            <h3>Monthly Revenue</h3>
            <p className="kpi-value" style={{ color: 'var(--accent-blue)' }}>
              ₹{Number(dashboardData?.monthlySales || 0).toLocaleString('en-IN')}
            </p>
            <span className="kpi-meta-sub">{dashboardData?.monthlyBills || 0} bills this month</span>
          </div>
        </div>

        <div className="kpi-card">
          <div className="kpi-content">
            <h3>Monthly Expenses</h3>
            <p className="kpi-value" style={{ color: '#d97706' }}>
              ₹{Number(dashboardData?.monthlyExpenses || 0).toLocaleString('en-IN')}
            </p>
            <span className="kpi-meta-sub">Operating costs recorded this month</span>
          </div>
        </div>

        <div className="kpi-card">
          <div className="kpi-content">
            <h3>Completed Tasks</h3>
            <p className="kpi-value" style={{ color: '#059669' }}>{dashboardData?.completedTasks || 0}</p>
            <span className="kpi-meta-sub">{dashboardData?.overdueTasks || 0} overdue</span>
          </div>
        </div>
      </div>

      {/* Worker performance, deliveries and inventory alerts */}
      <div className="section" style={{ marginTop: '24px' }}>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '14px', gap: 12, flexWrap: 'wrap' }}>
          <div>
            <h3>Workforce Performance</h3>
            <span style={{ fontSize: '13px', color: 'var(--text-secondary)' }}>
              Task completion and attendance per worker. Small workloads are not ranked.
            </span>
          </div>
          <button onClick={() => navigate('/tasks')} className="btn btn-secondary btn-sm">Assign Task</button>
        </div>
        {(!dashboardData?.workerPerformance || dashboardData.workerPerformance.length === 0) ? (
          <div className="empty-state"><p>No workers are registered for this branch yet.</p></div>
        ) : (
          <div className="table-container">
            <table className="data-table">
              <thead>
                <tr><th>Worker</th><th>Designation</th><th>Assigned</th><th>Completed</th><th>Overdue</th><th>Completion</th><th>Today</th></tr>
              </thead>
              <tbody>
                {dashboardData.workerPerformance.map(worker => (
                  <tr key={worker.workerId}>
                    <td><strong>{worker.name}</strong></td>
                    <td>{worker.designation}</td>
                    <td>{worker.assigned}</td>
                    <td>{worker.completed}</td>
                    <td>{worker.overdue}</td>
                    <td>{worker.assigned > 0 ? `${Number(worker.completionRate).toFixed(1)}%` : 'No tasks'}</td>
                    <td>
                      <span className={`status-badge ${worker.presentToday ? 'active' : 'pending'}`}>
                        {worker.presentToday ? 'Present' : 'Not marked'}
                      </span>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      <div className="section" style={{ marginTop: '24px' }}>
        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(min(100%, 280px), 1fr))', gap: 16 }}>
          <div>
            <h3>Inventory Alerts</h3>
            {(!dashboardData?.inventoryAlerts || dashboardData.inventoryAlerts.length === 0) ? (
              <div className="empty-state"><p>All tracked items are above their minimum level.</p></div>
            ) : (
              <div className="table-container">
                <table className="data-table">
                  <thead><tr><th>Item</th><th>Stock</th><th>Minimum</th></tr></thead>
                  <tbody>
                    {dashboardData.inventoryAlerts.map(item => (
                      <tr key={item.id}>
                        <td>{item.name}</td>
                        <td style={{ color: 'var(--danger)', fontWeight: 600 }}>{Number(item.quantity)} {item.unit}</td>
                        <td>{Number(item.minimumStockLevel)}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </div>
          <div>
            <h3>Delivery Tracking</h3>
            <div className="summary-cards" style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(min(100%, 95px), 1fr))', gap: 10 }}>
              <div className="summary-card"><h4>Pending</h4><p className="summary-value">{dashboardData?.deliveryTracking?.pending ?? 0}</p></div>
              <div className="summary-card"><h4>In transit</h4><p className="summary-value">{dashboardData?.deliveryTracking?.inTransit ?? 0}</p></div>
              <div className="summary-card"><h4>Delayed</h4><p className="summary-value" style={{ color: 'var(--danger)' }}>{dashboardData?.deliveryTracking?.delayed ?? 0}</p></div>
            </div>
            <button onClick={() => navigate('/logistics')} className="btn btn-secondary btn-sm" style={{ marginTop: 10 }}>Open Logistics</button>
          </div>
        </div>
      </div>

      {/* Category Specific Operational Pipeline */}
      {isShop ? (
        <>
          {/* Shop Retail Pipeline */}
          <div className="section" style={{ marginTop: '24px' }}>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '14px' }}>
              <div>
                <h3>Retail Register & Shop Telemetry</h3>
                <span style={{ fontSize: '13px', color: 'var(--text-secondary)' }}>
                  Real-time store activity, completed counter bills, and inventory turnover.
                </span>
              </div>
              <button onClick={() => navigate('/billing')} className="btn btn-primary btn-sm">
                + New Customer Bill
              </button>
            </div>

            <div className="kpi-grid">
              <div className="kpi-card">
                <div className="kpi-content">
                  <h3>Today's Bills</h3>
                  <p className="kpi-value" style={{ color: 'var(--accent-blue)' }}>
                    {dashboardData?.todayBills || 0}
                  </p>
                  <span className="kpi-meta-sub">Completed customer transactions</span>
                </div>
              </div>

              <div className="kpi-card">
                <div className="kpi-content">
                  <h3>Units Sold Today</h3>
                  <p className="kpi-value" style={{ color: '#059669' }}>
                    {dashboardData?.unitsSoldToday || 0}
                  </p>
                  <span className="kpi-meta-sub">Product items dispatched</span>
                </div>
              </div>

              <div className="kpi-card">
                <div className="kpi-content">
                  <h3>Tracked Products</h3>
                  <p className="kpi-value" style={{ color: '#64748b' }}>
                    {dashboardData?.currentStock || 0}
                  </p>
                  <span className="kpi-meta-sub">Unique items in store inventory</span>
                </div>
              </div>

              <div className="kpi-card">
                <div className="kpi-content">
                  <h3>Low Stock Alerts</h3>
                  <p className="kpi-value" style={{ color: dashboardData?.lowStockCount > 0 ? 'var(--danger)' : '#64748b' }}>
                    {dashboardData?.lowStockCount || 0}
                  </p>
                  <span className="kpi-meta-sub">Items below minimum reorder level</span>
                </div>
              </div>

              <div className="kpi-card">
                <div className="kpi-content">
                  <h3>Today's Expenses</h3>
                  <p className="kpi-value" style={{ color: '#d97706' }}>
                    ₹{dashboardData?.todayExpenses ? Number(dashboardData.todayExpenses).toLocaleString() : '0'}
                  </p>
                  <span className="kpi-meta-sub">Store operating costs logged</span>
                </div>
              </div>
            </div>
          </div>

          {/* Top Selling Products in this Shop */}
          <div className="section" style={{ marginTop: '24px' }}>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '14px' }}>
              <div>
                <h3>Top-Selling Shop Products</h3>
                <span style={{ fontSize: '13px', color: 'var(--text-secondary)' }}>
                  Most popular retail items ranked by customer purchase volume.
                </span>
              </div>
            </div>

            {(!dashboardData?.topSellingProducts || dashboardData.topSellingProducts.length === 0) ? (
              <div className="empty-state">
                <p>No product sales recorded yet today. Complete bills in the POS to view analytics.</p>
              </div>
            ) : (
              <div className="table-container">
                <table className="data-table">
                  <thead>
                    <tr>
                      <th>Product</th>
                      <th>Units Sold</th>
                      <th>Total Sales Volume (₹)</th>
                    </tr>
                  </thead>
                  <tbody>
                    {dashboardData.topSellingProducts.map((p, idx) => (
                      <tr key={idx}>
                        <td><strong>{p.name || p.productName || p.product_name}</strong></td>
                        <td><span className="badge badge-info">{Number(p.count ?? p.totalQuantity ?? p.total_quantity ?? 0)} units</span></td>
                        <td><strong>₹{Number(p.revenue ?? p.totalSales ?? p.total_sales ?? 0).toLocaleString()}</strong></td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </div>

          {/* Recent Counter Bills */}
          <div className="section" style={{ marginTop: '24px' }}>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '14px' }}>
              <div>
                <h3>Recent Completed Bills</h3>
                <span style={{ fontSize: '13px', color: 'var(--text-secondary)' }}>
                  Latest retail transactions processed at this branch.
                </span>
              </div>
              <button onClick={() => navigate('/billing')} className="btn btn-secondary btn-sm">
                View All Bills
              </button>
            </div>

            {(!dashboardData?.recentBills || dashboardData.recentBills.length === 0) ? (
              <div className="empty-state">
                <p>No bills generated today yet.</p>
              </div>
            ) : (
              <div className="table-container">
                <table className="data-table">
                  <thead>
                    <tr>
                      <th>Bill #</th>
                      <th>Customer</th>
                      <th>Payment Method</th>
                      <th>Total Amount</th>
                      <th>Assisted By</th>
                      <th>Date & Time</th>
                    </tr>
                  </thead>
                  <tbody>
                    {dashboardData.recentBills.map(bill => (
                      <tr key={bill.id}>
                        <td><span className="code-pill">{bill.billNumber || '#' + bill.id}</span></td>
                        <td>
                          <strong>{bill.customerName || 'Walk-in Customer'}</strong>
                          {bill.customerPhone && (
                            <div style={{ fontSize: '11px', color: 'var(--text-muted)' }}>{bill.customerPhone}</div>
                          )}
                        </td>
                        <td><span className="badge badge-info">{bill.paymentMethod}</span></td>
                        <td><strong>₹{Number(bill.totalAmount || 0).toFixed(2)}</strong></td>
                        <td>{bill.assistedBy?.user?.name || <span style={{ color: 'var(--text-muted)' }}>Direct / Register</span>}</td>
                        <td>{bill.createdAt ? new Date(bill.createdAt).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' }) : '—'}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </div>
        </>
      ) : (
        <>
          {/* Restaurant Live Operations Pipeline Grid */}
          <div className="section" style={{ marginTop: '24px' }}>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '14px' }}>
              <div>
                <h3>Live Restaurant Order Pipeline</h3>
                <span style={{ fontSize: '13px', color: 'var(--text-secondary)' }}>
                  Real-time progression from table order creation to kitchen prep and cashier settlement.
                </span>
              </div>
            </div>

            <div className="kpi-grid">
              <div className="kpi-card">
                <div className="kpi-content">
                  <h3>Today's Orders</h3>
                  <p className="kpi-value" style={{ color: 'var(--accent-blue)' }}>
                    {dashboardData?.todayOrders || 0}
                  </p>
                  <span className="kpi-meta-sub">Total orders generated today</span>
                </div>
              </div>

              <div className="kpi-card">
                <div className="kpi-content">
                  <h3>Pending Kitchen</h3>
                  <p className="kpi-value" style={{ color: '#64748b' }}>
                    {dashboardData?.pendingOrders || 0}
                  </p>
                  <span className="kpi-meta-sub">Awaiting chef acceptance</span>
                </div>
              </div>

              <div className="kpi-card">
                <div className="kpi-content">
                  <h3>In Preparation</h3>
                  <p className="kpi-value" style={{ color: '#d97706' }}>
                    {dashboardData?.preparingOrders || 0}
                  </p>
                  <span className="kpi-meta-sub">Actively cooking in kitchen</span>
                </div>
              </div>

              <div className="kpi-card">
                <div className="kpi-content">
                  <h3>Ready to Serve</h3>
                  <p className="kpi-value" style={{ color: '#059669' }}>
                    {dashboardData?.readyOrders || 0}
                  </p>
                  <span className="kpi-meta-sub">Prepared, awaiting waiter</span>
                </div>
              </div>

              <div className="kpi-card">
                <div className="kpi-content">
                  <h3>Completed & Billed</h3>
                  <p className="kpi-value" style={{ color: 'var(--success)' }}>
                    {dashboardData?.completedOrders || 0}
                  </p>
                  <span className="kpi-meta-sub">Paid & inventory deducted</span>
                </div>
              </div>
            </div>
          </div>

          {/* Recent Live Orders Stream */}
          <div className="section" style={{ marginTop: '24px' }}>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '14px' }}>
              <div>
                <h3>Recent Restaurant Orders Activity</h3>
                <span style={{ fontSize: '13px', color: 'var(--text-secondary)' }}>
                  Latest transactions across dining tables and takeaway counters.
                </span>
              </div>
            </div>

            {recentOrders.length === 0 ? (
              <div className="empty-state">
                <p>No restaurant orders recorded today yet.</p>
              </div>
            ) : (
              <div className="table-container">
                <table className="data-table">
                  <thead>
                    <tr>
                      <th>Order</th>
                      <th>Table</th>
                      <th>Customer</th>
                      <th>Ordered Dishes</th>
                      <th>Amount</th>
                      <th>Status</th>
                      <th>Time</th>
                    </tr>
                  </thead>
                  <tbody>
                    {recentOrders.map(order => (
                      <tr key={order.id}>
                        <td><strong>#{order.id}</strong></td>
                        <td><span className="code-pill">{order.tableNumber}</span></td>
                        <td>{order.customerName || 'Walk-in'}</td>
                        <td>
                          {order.items?.map(it => `${it.quantity}x ${it.menuItemName}`).join(', ') || '—'}
                        </td>
                        <td><strong>₹{Number(order.totalAmount || 0).toLocaleString()}</strong></td>
                        <td>
                          <span className={`status-badge ${order.status ? order.status.toLowerCase() : 'pending'}`}>
                            {order.status}
                          </span>
                        </td>
                        <td>
                          {order.createdAt ? new Date(order.createdAt).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' }) : '—'}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </div>
        </>
      )}

      {/* Incident & Issue Alerts Section */}
      <div className="section" style={{ marginTop: '24px' }}>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '14px' }}>
          <div>
            <h3>Staff Incident & Maintenance Reports</h3>
            <span style={{ fontSize: '13px', color: 'var(--text-secondary)' }}>
              Reported facility, stock shortage, or equipment issues from staff members.
            </span>
          </div>
          {dashboardData?.openIssues > 0 && (
            <span className="status-badge inactive">
              {dashboardData.openIssues} Open Incidents
            </span>
          )}
        </div>

        {recentIssues.length === 0 ? (
          <div className="empty-state">
            <p>No operational issues or equipment malfunctions reported for this branch.</p>
          </div>
        ) : (
          <div className="table-container">
            <table className="data-table">
              <thead>
                <tr>
                  <th>Reporter</th>
                  <th>Category</th>
                  <th>Description</th>
                  <th>Reported Time</th>
                  <th>Status</th>
                </tr>
              </thead>
              <tbody>
                {recentIssues.map(issue => (
                  <tr key={issue.id}>
                    <td>
                      <strong>{issue.worker?.user?.name || issue.worker?.employeeId || 'Staff Worker'}</strong>
                      <div style={{ fontSize: '11px', color: 'var(--text-muted)' }}>
                        {issue.worker?.designation || 'Specialist'}
                      </div>
                    </td>
                    <td>
                      <span className="code-pill">
                        {issue.category}
                      </span>
                    </td>
                    <td style={{ maxWidth: '340px' }}>{issue.description}</td>
                    <td>
                      {issue.createdAt ? new Date(issue.createdAt).toLocaleString([], { dateStyle: 'short', timeStyle: 'short' }) : '—'}
                    </td>
                    <td>
                      <span className={`status-badge ${issue.status === 'OPEN' ? 'pending' : 'completed'}`}>
                        {issue.status}
                      </span>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      {/* Quick Action Modules */}
      <div className="section" style={{ marginTop: '24px' }}>
        <h3>Operational Dispatch & Quick Actions</h3>
        <div className="action-grid">
          <button onClick={() => navigate('/workers')} className="action-card">
            <span>Staff & Worker Management</span>
          </button>
          <button onClick={() => navigate('/inventory')} className="action-card">
            <span>Inventory Register</span>
          </button>
          <button onClick={() => navigate('/attendance')} className="action-card">
            <span>Attendance Log</span>
          </button>
          <button onClick={() => navigate('/tasks')} className="action-card">
            <span>Task Assignments</span>
          </button>
          <button onClick={() => navigate('/billing')} className="action-card">
            <span>POS Billing</span>
          </button>
        </div>
      </div>
    </AppShell>
  );
}

export default AdminDashboard;
