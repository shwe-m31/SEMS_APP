import React, { useState, useEffect, useMemo } from 'react';
import { useNavigate } from 'react-router-dom';
import {
  Bar,
  BarChart,
  CartesianGrid,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts';
import { useAuth } from '../context/AuthContext';
import { salesAPI, branchAPI } from '../services/api';
import AppShell from '../components/AppShell';
import './Dashboard.css';

const toIsoDate = (date) => date.toISOString().split('T')[0];

const defaultStartDate = () => {
  const d = new Date();
  d.setDate(d.getDate() - 30);
  return toIsoDate(d);
};

function SalesManagement() {
  const { user } = useAuth();
  const navigate = useNavigate();
  const [sales, setSales] = useState([]);
  const [branches, setBranches] = useState([]);
  const [selectedBranch, setSelectedBranch] = useState(user?.branchId ? String(user.branchId) : '');
  const [startDate, setStartDate] = useState(defaultStartDate);
  const [endDate, setEndDate] = useState(() => toIsoDate(new Date()));
  const [searchTerm, setSearchTerm] = useState('');
  const [totalSales, setTotalSales] = useState(0);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    if (user?.role === 'OWNER') {
      fetchBranches();
    }
  }, [user]);

  useEffect(() => {
    fetchSales();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [selectedBranch, startDate, endDate, user]);

  const fetchSales = async () => {
    try {
      const branchId = selectedBranch || user?.branchId || '';
      const response = startDate && endDate
        ? await salesAPI.getByBranchAndDateRange(branchId, startDate, endDate)
        : await salesAPI.getByBranch(branchId);

      const rows = response.data || [];
      setSales(rows);

      if (startDate && endDate) {
        try {
          const totalResponse = await salesAPI.getTotalByBranch(branchId, startDate, endDate);
          setTotalSales(Number(totalResponse.data?.totalSales || 0));
        } catch {
          setTotalSales(rows.reduce((sum, s) => sum + Number(s.amount || 0), 0));
        }
      } else {
        setTotalSales(rows.reduce((sum, s) => sum + Number(s.amount || 0), 0));
      }
    } catch (error) {
      console.error('Error fetching sales:', error);
      alert('Failed to fetch sales');
    } finally {
      setLoading(false);
    }
  };

  const fetchBranches = async () => {
    try {
      const response = await branchAPI.getAll();
      setBranches(response.data || []);
    } catch (error) {
      console.error('Error fetching branches:', error);
    }
  };

  const handleBranchChange = (e) => {
    setSelectedBranch(e.target.value);
  };

  const handleDateChange = (e) => {
    if (e.target.name === 'startDate') {
      setStartDate(e.target.value);
    } else {
      setEndDate(e.target.value);
    }
  };

  const filteredSales = useMemo(() => {
    if (!searchTerm.trim()) return sales;
    const q = searchTerm.toLowerCase();
    return sales.filter(sale =>
      (sale.productName || '').toLowerCase().includes(q) ||
      (sale.bill?.billNumber || '').toLowerCase().includes(q) ||
      (sale.branch?.name || '').toLowerCase().includes(q)
    );
  }, [sales, searchTerm]);

  const filteredRevenue = useMemo(
    () => filteredSales.reduce((sum, s) => sum + Number(s.amount || 0), 0),
    [filteredSales]
  );

  const totalUnitsSold = useMemo(
    () => filteredSales.reduce((sum, s) => sum + Number(s.quantity || 0), 0),
    [filteredSales]
  );

  const dailyTrend = useMemo(() => {
    const byDate = {};
    filteredSales.forEach(s => {
      const key = s.saleDate || 'Unknown';
      byDate[key] = (byDate[key] || 0) + Number(s.amount || 0);
    });
    return Object.entries(byDate)
      .sort((a, b) => a[0].localeCompare(b[0]))
      .map(([date, revenue]) => ({ date, revenue: Math.round(revenue * 100) / 100 }));
  }, [filteredSales]);

  const bestSellingProducts = useMemo(() => {
    const map = {};
    filteredSales.forEach(s => {
      const name = s.productName || 'Item';
      if (!map[name]) map[name] = { name, quantity: 0, revenue: 0, count: 0 };
      map[name].quantity += Number(s.quantity || 0);
      map[name].revenue += Number(s.amount || 0);
      map[name].count += 1;
    });
    return Object.values(map)
      .sort((a, b) => b.revenue - a.revenue)
      .slice(0, 8);
  }, [filteredSales]);

  if (loading) {
    return (
      <AppShell pageTitle="Sales Ledger">
        <div className="loading">Loading sales...</div>
      </AppShell>
    );
  }

  const dashboardPath = user?.role === 'OWNER' ? '/owner-dashboard' : '/admin-dashboard';
  const displayedTotal = searchTerm.trim() ? filteredRevenue : totalSales;

  return (
    <AppShell pageTitle="Sales Ledger">
      <div className="dashboard-header">
        <div>
          <h2>Sales Management</h2>
          <p className="subtitle">Live sales ledger derived from settled bills, with product performance and daily revenue trends.</p>
        </div>
        <div className="header-actions-group">
          <button onClick={() => navigate(dashboardPath)} className="btn btn-secondary">Back to Dashboard</button>
          <button onClick={fetchSales} className="btn btn-primary">Refresh</button>
        </div>
      </div>

      <div className="filter-section">
        {user?.role === 'OWNER' && (
          <div className="filter-group">
            <label>Branch</label>
            <select value={selectedBranch} onChange={handleBranchChange}>
              <option value="">All Branches</option>
              {branches.map(branch => (
                <option key={branch.id} value={branch.id}>{branch.name}</option>
              ))}
            </select>
          </div>
        )}
        <div className="filter-group">
          <label>From</label>
          <input
            type="date"
            name="startDate"
            value={startDate}
            max={endDate || undefined}
            onChange={handleDateChange}
          />
        </div>
        <div className="filter-group">
          <label>To</label>
          <input
            type="date"
            name="endDate"
            value={endDate}
            min={startDate || undefined}
            onChange={handleDateChange}
          />
        </div>
        <div className="filter-group">
          <label>Search</label>
          <input
            type="search"
            value={searchTerm}
            onChange={(e) => setSearchTerm(e.target.value)}
            placeholder="Product, bill #, branch..."
          />
        </div>
      </div>

      <div className="sales-summary">
        <div className="summary-card">
          <h3>Total Sales</h3>
          <p className="summary-value">₹{displayedTotal.toLocaleString('en-IN', { maximumFractionDigits: 2 })}</p>
          <span className="summary-sub">{startDate} to {endDate}</span>
        </div>
        <div className="summary-card">
          <h3>Line Transactions</h3>
          <p className="summary-value">{filteredSales.length}</p>
          <span className="summary-sub">Recorded sale items</span>
        </div>
        <div className="summary-card">
          <h3>Units Sold</h3>
          <p className="summary-value">{totalUnitsSold.toLocaleString('en-IN', { maximumFractionDigits: 2 })}</p>
          <span className="summary-sub">Across all selected items</span>
        </div>
        <div className="summary-card">
          <h3>Average per Line</h3>
          <p className="summary-value">
            ₹{filteredSales.length > 0 ? (displayedTotal / filteredSales.length).toFixed(2) : '0.00'}
          </p>
          <span className="summary-sub">Mean line revenue</span>
        </div>
      </div>

      {dailyTrend.length > 0 && (
        <div className="section">
          <div className="section-header-row">
            <div>
              <h3>Daily Revenue Trend</h3>
              <p className="subtitle">Aggregated from recorded bill-linked sales in the selected period.</p>
            </div>
          </div>
          <div style={{ width: '100%', height: 260 }}>
            <ResponsiveContainer>
              <BarChart data={dailyTrend}>
                <CartesianGrid strokeDasharray="3 3" stroke="var(--border-subtle)" />
                <XAxis dataKey="date" tick={{ fontSize: 12, fill: 'var(--text-secondary)' }} />
                <YAxis tick={{ fontSize: 12, fill: 'var(--text-secondary)' }} />
                <Tooltip
                  formatter={(value) => [`₹${Number(value).toLocaleString('en-IN')}`, 'Revenue']}
                  contentStyle={{
                    backgroundColor: 'var(--bg-surface)',
                    borderColor: 'var(--border-subtle)',
                    borderRadius: 8,
                    color: 'var(--text-primary)',
                  }}
                />
                <Bar dataKey="revenue" fill="var(--brand-primary)" radius={[6, 6, 0, 0]} />
              </BarChart>
            </ResponsiveContainer>
          </div>
        </div>
      )}

      {bestSellingProducts.length > 0 && (
        <div className="section">
          <div className="section-header-row">
            <div>
              <h3>Best-Selling Products</h3>
              <p className="subtitle">Top products ranked by total revenue in the selected period.</p>
            </div>
          </div>
          <div className="table-container">
            <table className="data-table">
              <thead>
                <tr>
                  <th>Product</th>
                  <th>Quantity Sold</th>
                  <th>Transactions</th>
                  <th>Total Revenue</th>
                </tr>
              </thead>
              <tbody>
                {bestSellingProducts.map(item => (
                  <tr key={item.name}>
                    <td><strong>{item.name}</strong></td>
                    <td>{item.quantity}</td>
                    <td>{item.count}</td>
                    <td><strong>₹{item.revenue.toLocaleString('en-IN', { maximumFractionDigits: 2 })}</strong></td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      )}

      <div className="section">
        <div className="section-header-row">
          <div>
            <h3>Sales History ({filteredSales.length})</h3>
            <p className="subtitle">Every row corresponds to an itemized bill entry.</p>
          </div>
        </div>
        <div className="table-container">
          <table className="data-table">
            <thead>
              <tr>
                <th>ID</th>
                <th>Bill #</th>
                <th>Date</th>
                <th>Branch</th>
                <th>Product</th>
                <th>Quantity</th>
                <th>Revenue</th>
                <th>Payment</th>
              </tr>
            </thead>
            <tbody>
              {filteredSales.map(sale => (
                <tr key={sale.id}>
                  <td><span className="code-pill">#{sale.id}</span></td>
                  <td>
                    <span className="code-pill">{sale.bill?.billNumber || (sale.bill?.id ? `#${sale.bill.id}` : '—')}</span>
                  </td>
                  <td>{sale.saleDate ? new Date(sale.saleDate).toLocaleDateString() : '—'}</td>
                  <td>{sale.branch?.name || '—'}</td>
                  <td><strong>{sale.productName || sale.product?.name || '—'}</strong></td>
                  <td>{sale.quantity}</td>
                  <td><strong>₹{Number(sale.amount || 0).toFixed(2)}</strong></td>
                  <td>{sale.bill?.paymentMethod || '—'}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>

        {filteredSales.length === 0 && (
          <div className="empty-state">
            <p>No sales records found for the selected period.</p>
          </div>
        )}
      </div>
    </AppShell>
  );
}

export default SalesManagement;
