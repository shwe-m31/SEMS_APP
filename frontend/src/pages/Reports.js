import React, { useEffect, useMemo, useState } from 'react';
import { useAuth } from '../context/AuthContext';
import { branchAPI, reportsAPI } from '../services/api';
import AppShell from '../components/AppShell';
import './Dashboard.css';

const toIsoDate = (date) => date.toISOString().split('T')[0];

const defaultFrom = () => {
  const date = new Date();
  date.setDate(date.getDate() - 30);
  return toIsoDate(date);
};

const isMoneyKey = (key) => /revenue|amount|expense|profit|value|subtotal|discount|tax|total|minimum/i.test(key);
const isPercentKey = (key) => /percent/i.test(key);

const formatCell = (key, value) => {
  if (value === null || value === undefined || value === '') return '—';
  if (typeof value === 'boolean') return value ? 'Yes' : 'No';
  if (isPercentKey(key)) return `${Number(value).toFixed(1)}%`;
  if (isMoneyKey(key)) return `₹${Number(value).toLocaleString('en-IN', { maximumFractionDigits: 2 })}`;
  return String(value);
};

const summaryLabel = (key) =>
  key
    .replace(/([A-Z])/g, ' $1')
    .replace(/^./, (char) => char.toUpperCase())
    .trim();

const formatSummary = (key, value) => {
  if (value === null || value === undefined) return '—';
  if (typeof value === 'object') {
    return Object.entries(value)
      .map(([innerKey, innerValue]) => `${summaryLabel(innerKey)}: ${formatCell(innerKey, innerValue)}`)
      .join(' · ');
  }
  return formatCell(key, value);
};

function Reports() {
  const { user } = useAuth();
  const [branches, setBranches] = useState([]);
  const [branchId, setBranchId] = useState(user?.branchId ? String(user.branchId) : '');
  const [catalog, setCatalog] = useState([]);
  const [type, setType] = useState('daily-sales');
  const [from, setFrom] = useState(defaultFrom());
  const [to, setTo] = useState(toIsoDate(new Date()));
  const [report, setReport] = useState(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');
  const [search, setSearch] = useState('');
  const [exporting, setExporting] = useState(false);
  const [page, setPage] = useState(1);
  const rowsPerPage = 25;

  const isOwner = user?.role === 'OWNER';

  useEffect(() => {
    reportsAPI.catalog()
      .then(response => setCatalog(response.data))
      .catch(() => setCatalog([{ type: 'daily-sales', label: 'Daily Sales Report' }]));
    if (isOwner) {
      branchAPI.getAll()
        .then(response => setBranches(response.data || []))
        .catch(() => setBranches([]));
    }
  }, [isOwner]);

  const generate = async () => {
    setLoading(true);
    setError('');
    try {
      const response = await reportsAPI.get({
        type,
        branchId: branchId || undefined,
        from,
        to,
      });
      setReport(response.data);
      setPage(1);
    } catch (err) {
      setError(err.response?.data?.message || 'Unable to generate this report.');
      setReport(null);
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    generate();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [type, branchId, from, to]);

  const filteredRows = useMemo(() => {
    if (!report) return [];
    if (!search.trim()) return report.rows || [];
    const needle = search.toLowerCase();
    return (report.rows || []).filter(row =>
      Object.values(row).some(value => String(value ?? '').toLowerCase().includes(needle))
    );
  }, [report, search]);

  const pageCount = Math.max(1, Math.ceil(filteredRows.length / rowsPerPage));
  const visibleRows = filteredRows.slice((page - 1) * rowsPerPage, page * rowsPerPage);

  const downloadCsv = async () => {
    setExporting(true);
    setError('');
    try {
      const response = await reportsAPI.exportCsv({
        type,
        branchId: branchId || undefined,
        from,
        to,
      });
      const url = window.URL.createObjectURL(new Blob([response.data], { type: 'text/csv;charset=utf-8' }));
      const link = document.createElement('a');
      link.href = url;
      link.download = `YourHub360-${type}-${from}-to-${to}.csv`;
      document.body.appendChild(link);
      link.click();
      link.remove();
      window.URL.revokeObjectURL(url);
    } catch (err) {
      setError('CSV export failed. Try generating the report again.');
    } finally {
      setExporting(false);
    }
  };

  return (
    <AppShell pageTitle="Business Reports">
      <style>{`
        @media print {
          .app-sidebar, .app-header, .no-print { display: none !important; }
          .app-main-content { padding: 0 !important; }
          .section, .report-container { box-shadow: none !important; }
        }
      `}</style>

      <div className="dashboard-header no-print">
        <div>
          <h2>Reports</h2>
          <p className="page-lead" style={{ margin: '4px 0 0 0' }}>
            Every figure below is generated from the live database for the selected period.
          </p>
        </div>
        <div style={{ display: 'flex', gap: 8 }}>
          <button onClick={downloadCsv} className="btn btn-secondary" disabled={!report || exporting}>
            {exporting ? 'Preparing...' : 'Export CSV'}
          </button>
          <button onClick={() => window.print()} className="btn btn-primary" disabled={!report}>
            Print / Save PDF
          </button>
        </div>
      </div>

      <div className="filter-section no-print">
        <div className="filter-group">
          <label>Report type:</label>
          <select value={type} onChange={(e) => setType(e.target.value)}>
            {(catalog.length ? catalog : [{ type, label: 'Report' }]).map(option => (
              <option key={option.type} value={option.type}>{option.label}</option>
            ))}
          </select>
        </div>
        {isOwner ? (
          <div className="filter-group">
            <label>Branch:</label>
            <select value={branchId} onChange={(e) => setBranchId(e.target.value)}>
              <option value="">All branches</option>
              {branches.map(branch => (
                <option key={branch.id} value={branch.id}>{branch.name}</option>
              ))}
            </select>
          </div>
        ) : (
          <div className="filter-group">
            <label>Branch:</label>
            <input value={user?.branchName || 'Assigned branch'} readOnly />
          </div>
        )}
        <div className="filter-group">
          <label>From:</label>
          <input type="date" value={from} max={to} onChange={(e) => setFrom(e.target.value)} />
        </div>
        <div className="filter-group">
          <label>To:</label>
          <input type="date" value={to} min={from} onChange={(e) => setTo(e.target.value)} />
        </div>
        <div className="filter-group no-print">
          <label>Search rows</label>
          <input value={search} onChange={(e) => setSearch(e.target.value)} placeholder="Product, worker, bill..." />
        </div>
        <div className="filter-actions no-print">
          <button onClick={generate} className="btn btn-primary" disabled={loading}>
            {loading ? 'Generating...' : 'Generate'}
          </button>
        </div>
      </div>

      {error && <div className="empty-state"><p style={{ color: 'var(--danger)' }}>{error}</p></div>}

      {!error && loading && <div className="loading">Running report query...</div>}

      {!error && !loading && report && (
        <div className="report-container">
          <div style={{ marginBottom: 12 }}>
            <h3 style={{ marginBottom: 2 }}>{report.title}</h3>
            <span style={{ fontSize: 12, color: 'var(--text-secondary)' }}>
              {report.from} to {report.to} · {report.branches?.map(b => b.name).join(', ') || 'Branch'} · Generated {new Date(report.generatedAt).toLocaleString()}
            </span>
          </div>

          <div className="report-summary">
            <h3>Summary</h3>
            <div className="summary-cards" style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(min(100%, 170px), 1fr))', gap: 12 }}>
              {Object.entries(report.summary || {}).map(([key, value]) => (
                <div className="summary-card" key={key}>
                  <h4>{summaryLabel(key)}</h4>
                  <p className="summary-value" style={{ fontSize: typeof value === 'object' ? 12 : undefined }}>
                    {formatSummary(key, value)}
                  </p>
                </div>
              ))}
            </div>
          </div>

          <div className="report-details">
            <h3>Detailed records ({filteredRows.length})</h3>
            {filteredRows.length === 0 ? (
              <div className="empty-state">
                <p>No records match this report and period. Try a wider date range.</p>
              </div>
            ) : (
              <>
                <div className="table-container">
                  <table className="data-table">
                    <thead>
                      <tr>
                        {(report.columns || []).map(column => (
                          <th key={column.key}>{column.label}</th>
                        ))}
                      </tr>
                    </thead>
                    <tbody>
                      {visibleRows.map((row, index) => (
                        <tr key={index}>
                          {(report.columns || []).map(column => (
                            <td key={column.key}>{formatCell(column.key, row[column.key])}</td>
                          ))}
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
                <div className="no-print" style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginTop: 12 }}>
                  <span style={{ fontSize: 12, color: 'var(--text-secondary)' }}>
                    Page {page} of {pageCount} · {filteredRows.length} row(s)
                  </span>
                  <div style={{ display: 'flex', gap: 8 }}>
                    <button className="btn btn-secondary btn-sm" disabled={page <= 1} onClick={() => setPage(p => p - 1)}>
                      Previous
                    </button>
                    <button className="btn btn-secondary btn-sm" disabled={page >= pageCount} onClick={() => setPage(p => p + 1)}>
                      Next
                    </button>
                  </div>
                </div>
              </>
            )}
          </div>
        </div>
      )}
    </AppShell>
  );
}

export default Reports;
