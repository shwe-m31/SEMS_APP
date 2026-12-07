import React, { useEffect, useMemo, useState } from 'react';
import {
  Bar,
  BarChart,
  CartesianGrid,
  ComposedChart,
  Legend,
  Line,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts';
import { useAuth } from '../context/AuthContext';
import { aiAPI } from '../services/api';
import AppShell from '../components/AppShell';
import './AiInsights.css';
import './Dashboard.css';

const money = (value) => `₹${Number(value || 0).toLocaleString('en-IN', { maximumFractionDigits: 2 })}`;
const percent = (value) => `${Number(value || 0).toFixed(1)}%`;

const severityClass = (severity) => `severity-${String(severity || 'medium').toLowerCase()}`;
const riskClass = (risk) => {
  if (risk === 'CRITICAL') return 'status-badge inactive';
  if (risk === 'LOW' || risk === 'DEPLETING') return 'status-badge pending';
  return 'status-badge active';
};

function SectionCard({ title, subtitle, children, tag }) {
  return (
    <div className="ai-card" style={{ gridColumn: 'span 12' }}>
      <div className="ai-card-header">
        <div>
          <h3>{title}</h3>
          {subtitle && (
            <p style={{ margin: '4px 0 0', fontSize: 12, color: 'var(--text-secondary)' }}>{subtitle}</p>
          )}
        </div>
        {tag && <span className="ai-card-tag">{tag}</span>}
      </div>
      <div className="ai-card-body">{children}</div>
    </div>
  );
}

function InsightList({ insights, emptyMessage }) {
  if (!insights || insights.length === 0) {
    return <p className="no-anomalies">{emptyMessage || 'No insights available for this period.'}</p>;
  }
  return (
    <ul style={{ margin: '10px 0 0', paddingLeft: 18, fontSize: 13, lineHeight: 1.7 }}>
      {insights.map((insight, index) => (
        <li key={index}>{insight}</li>
      ))}
    </ul>
  );
}

function Confidence({ value, basis }) {
  return (
    <div className="forecast-item">
      <span className="label">Data confidence</span>
      <span className="value">
        {value != null ? `${value}%` : '—'}
        {basis && <span style={{ display: 'block', fontSize: 11, color: 'var(--text-muted)' }}>{basis}</span>}
      </span>
    </div>
  );
}

function AiInsights() {
  const { user } = useAuth();
  const [branchId, setBranchId] = useState(user?.branchId ? String(user.branchId) : '');
  const [days, setDays] = useState('30');
  const [data, setData] = useState(null);
  const [mlForecast, setMlForecast] = useState(null);
  const [mlLoading, setMlLoading] = useState(false);
  const [training, setTraining] = useState(false);
  const [trainNotice, setTrainNotice] = useState('');
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  const fetchMlForecast = async () => {
    setMlLoading(true);
    try {
      const response = await aiAPI.getMlSalesForecast({
        branchId: branchId || undefined,
        horizonDays: 7,
      });
      setMlForecast(response.data);
    } catch {
      setMlForecast(null);
    } finally {
      setMlLoading(false);
    }
  };

  const fetchInsights = async () => {
    setLoading(true);
    setError('');
    try {
      const [insightsRes] = await Promise.all([
        aiAPI.getInsights({
          branchId: branchId || undefined,
          days,
        }),
        fetchMlForecast(),
      ]);
      setData(insightsRes.data);
    } catch (err) {
      setError(err.response?.data?.message || 'Unable to load business intelligence right now.');
    } finally {
      setLoading(false);
    }
  };

  const handleTrainMlModel = async () => {
    setTraining(true);
    setTrainNotice('');
    try {
      const res = await aiAPI.trainMlSalesModel(branchId || undefined);
      const results = res.data?.results || [];
      const approved = results.filter(r => r.status === 'APPROVED').length;
      const rejected = results.filter(r => r.status === 'REJECTED').length;
      const insufficient = results.filter(r => r.status === 'INSUFFICIENT_DATA').length;
      setTrainNotice(
        `Training complete (${results.length} branch${results.length === 1 ? '' : 'es'}): `
        + `${approved} promoted, ${rejected} rejected by baseline check, ${insufficient} insufficient data.`
      );
      await fetchMlForecast();
    } catch (err) {
      setTrainNotice(err.response?.data?.message || 'Unable to train ML sales model.');
    } finally {
      setTraining(false);
    }
  };

  useEffect(() => {
    fetchInsights();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [branchId, days]);

  const branches = data?.scope?.branches || [];
  const summary = data?.executiveSummary;
  const sales = data?.salesIntelligence;
  const inventory = data?.inventoryForecasting;
  const workforce = data?.workforceAnalytics;
  const expenses = data?.expenseIntelligence;
  const anomalies = data?.anomalies || [];

  const revenueSeries = useMemo(() => {
    if (!sales) return [];
    const byDate = new Map();
    (sales.trend || []).forEach(row => {
      byDate.set(row.date, { date: row.date, revenue: Number(row.revenue || 0) });
    });
    (sales.forecast || []).forEach(row => {
      const existing = byDate.get(row.date) || { date: row.date };
      byDate.set(row.date, { ...existing, forecast: Number(row.revenue || 0) });
    });
    if (mlForecast?.available && Array.isArray(mlForecast.forecasts)) {
      mlForecast.forecasts.forEach(row => {
        const existing = byDate.get(row.date) || { date: row.date };
        byDate.set(row.date, { ...existing, mlForecast: Number(row.predictedRevenue || 0) });
      });
    }
    return Array.from(byDate.values()).sort((a, b) => String(a.date).localeCompare(String(b.date)));
  }, [sales, mlForecast]);

  const expenseSeries = useMemo(() => {
    if (!expenses) return [];
    return (expenses.categories || []).map(row => ({
      category: row.category,
      amount: Number(row.amount || 0),
      previous: Number(row.previousAmount || 0),
    }));
  }, [expenses]);

  if (loading && !data) {
    return (
      <AppShell pageTitle="Business Intelligence">
        <div className="loading">Calculating insights from recorded operations...</div>
      </AppShell>
    );
  }

  return (
    <AppShell pageTitle="Business Intelligence">
      <div className="dashboard-header">
        <div>
          <h2>AI Business Insights</h2>
          <p className="page-lead" style={{ margin: '4px 0 0 0' }}>
            Statistical analysis of your recorded sales, stock, expenses, attendance and tasks.
          </p>
        </div>
      </div>

      <div className="filter-section">
        <div className="filter-group">
          <label htmlFor="ai-period">Analysis Period</label>
          <select id="ai-period" value={days} onChange={(e) => setDays(e.target.value)} aria-label="Analysis period">
            <option value="7">Last 7 days</option>
            <option value="30">Last 30 days</option>
            <option value="90">Last 90 days</option>
          </select>
        </div>
        <div className="filter-group">
          <label htmlFor="ai-branch">Branch</label>
          <select
            id="ai-branch"
            value={branchId}
            onChange={(e) => setBranchId(e.target.value)}
            aria-label="Branch filter"
            disabled={user?.role !== 'OWNER'}
          >
            {user?.role === 'OWNER' && <option value="">All branches</option>}
            {branches.map(branch => (
              <option key={branch.id} value={branch.id}>{branch.name}</option>
            ))}
          </select>
        </div>
        <div className="filter-actions">
          <button onClick={fetchInsights} className="btn btn-secondary" disabled={loading}>
            {loading ? 'Refreshing...' : 'Refresh'}
          </button>
        </div>
      </div>

      {error && (
        <div className="empty-state" style={{ borderColor: 'var(--danger)' }}>
          <p style={{ color: 'var(--danger)' }}>{error}</p>
        </div>
      )}

      {data && (
        <>
          <div className="ai-grid">
            <SectionCard
              title="Executive Summary"
              subtitle={`${data.scope.organizationName || 'Organization'} · ${data.scope.from} to ${data.scope.to}`}
              tag="Measured from records"
            >
              <p style={{ marginTop: 0, fontSize: 14, lineHeight: 1.7 }}>{summary?.headline}</p>
              <div className="summary-cards" style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(150px, 1fr))', gap: 12 }}>
                <div className="summary-card">
                  <h4>Revenue</h4>
                  <p className="summary-value">{money(summary?.revenue)}</p>
                  <span style={{ fontSize: 11, color: 'var(--text-muted)' }}>
                    {summary?.growthPercent != null && Number(summary.growthPercent) !== 0
                      ? `${Number(summary.growthPercent) > 0 ? 'Up' : 'Down'} ${percent(Math.abs(summary.growthPercent))} vs previous period`
                      : 'No comparable prior period'}
                  </span>
                </div>
                <div className="summary-card">
                  <h4>Expenses</h4>
                  <p className="summary-value">{money(summary?.expenses)}</p>
                  <span style={{ fontSize: 11, color: 'var(--text-muted)' }}>Recorded operating costs</span>
                </div>
                <div className="summary-card">
                  <h4>Estimated Gross Profit</h4>
                  <p className="summary-value">{money(summary?.estimatedGrossProfit)}</p>
                  <span style={{ fontSize: 11, color: 'var(--text-muted)' }}>Margin {percent(summary?.marginPercent)}</span>
                </div>
                <div className="summary-card">
                  <h4>Stock Alerts</h4>
                  <p className="summary-value">{summary?.lowStockCount ?? 0}</p>
                  <span style={{ fontSize: 11, color: 'var(--text-muted)' }}>{summary?.criticalStockCount ?? 0} critical</span>
                </div>
                <div className="summary-card">
                  <h4>Overdue Tasks</h4>
                  <p className="summary-value">{summary?.overdueTasks ?? 0}</p>
                  <span style={{ fontSize: 11, color: 'var(--text-muted)' }}>Completion {percent(summary?.completionRate)}</span>
                </div>
                <div className="summary-card">
                  <h4>Open Signals</h4>
                  <p className="summary-value">{summary?.anomalyCount ?? 0}</p>
                  <span style={{ fontSize: 11, color: 'var(--text-muted)' }}>{summary?.highPriorityAnomalies ?? 0} high priority</span>
                </div>
              </div>
              <div style={{ marginTop: 14, display: 'flex', gap: 8, flexWrap: 'wrap' }}>
                {(data.dataQuality || []).map(item => (
                  <span
                    key={item.area}
                    className="status-badge"
                    title={`${item.records} records (${item.required} recommended)`}
                    style={{
                      background: item.status === 'SUFFICIENT' ? 'var(--success-bg, #DCFCE7)' : 'var(--bg-secondary)',
                      color: item.status === 'SUFFICIENT' ? 'var(--success, #166534)' : 'var(--text-secondary)',
                    }}
                  >
                    {item.area}: {item.status === 'NO_DATA' ? 'no data' : `${item.records} records`}
                  </span>
                ))}
              </div>
            </SectionCard>

            <SectionCard
              title="Sales Intelligence"
              subtitle="Historical revenue, statistical trend, and Tribuo ML forecast"
              tag={mlForecast?.available ? 'Actual + Statistical + Tribuo ML' : 'Actual + trend forecast'}
            >
              {!sales?.sufficientData && (
                <p className="no-anomalies">
                  Only {sales?.transactions ?? 0} bill(s) recorded in this period. Treat the figures as indicative until more billing data exists.
                </p>
              )}
              <div style={{ height: 260, marginTop: 8 }}>
                <ResponsiveContainer width="100%" height="100%">
                  <ComposedChart data={revenueSeries}>
                    <CartesianGrid strokeDasharray="3 3" stroke="var(--border-subtle)" />
                    <XAxis dataKey="date" tick={{ fontSize: 10 }} interval="preserveStartEnd" />
                    <YAxis tick={{ fontSize: 10 }} />
                    <Tooltip formatter={(value) => money(value)} />
                    <Legend />
                    <Bar dataKey="revenue" name="Actual daily revenue" fill="#70152F" />
                    <Line dataKey="forecast" name="Statistical 7-day trend" stroke="#F59E0B" strokeWidth={2} dot={false} strokeDasharray="5 4" />
                    {mlForecast?.available && (
                      <Line dataKey="mlForecast" name="Tribuo ML forecast" stroke="#10B981" strokeWidth={2.5} dot={{ r: 3 }} />
                    )}
                  </ComposedChart>
                </ResponsiveContainer>
              </div>
              {!sales?.forecastAvailable && (
                <p style={{ fontSize: 12, color: 'var(--text-muted)' }}>
                  A statistical trend forecast needs at least 14 days of revenue history; it is not shown yet.
                </p>
              )}

              <div style={{ marginTop: 14, padding: 14, borderRadius: 6, background: 'var(--bg-secondary)', border: '1px solid var(--border-subtle)' }}>
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: 10 }}>
                  <div>
                    <strong style={{ fontSize: 13 }}>Tribuo Machine Learning Sales Forecast</strong>
                    <div style={{ fontSize: 12, color: 'var(--text-secondary)', marginTop: 2 }}>
                      {mlLoading
                        ? 'Checking ML model status...'
                        : mlForecast
                          ? `Method: ${mlForecast.predictionMethod === 'TRIBUO_RANDOM_FOREST_REGRESSION' ? 'Random Forest Regression (Tribuo)' : 'Statistical fallback / unavailable'} · Status: ${mlForecast.status}${mlForecast.modelVersion ? ` · v${mlForecast.modelVersion}` : ''}`
                          : 'ML forecast service unavailable; showing statistical trend.'}
                    </div>
                  </div>
                  {user?.role === 'OWNER' && (
                    <button
                      type="button"
                      onClick={handleTrainMlModel}
                      className="btn btn-secondary"
                      disabled={training || loading}
                      style={{ fontSize: 12, padding: '6px 12px' }}
                    >
                      {training ? 'Training ML Model...' : 'Train ML Model'}
                    </button>
                  )}
                </div>

                {trainNotice && (
                  <p style={{ margin: '8px 0 0', fontSize: 12, color: 'var(--accent-blue)' }}>{trainNotice}</p>
                )}

                {mlForecast && !mlForecast.available && (
                  <p style={{ margin: '8px 0 0', fontSize: 12, color: 'var(--text-secondary)' }}>
                    {mlForecast.message}
                  </p>
                )}

                {mlForecast?.dataSufficiency && (
                  <div style={{ marginTop: 8, fontSize: 12, color: 'var(--text-muted)' }}>
                    History: {mlForecast.dataSufficiency.operationalDays} operational day(s) ({mlForecast.dataSufficiency.nonZeroSalesDays} with sales)
                    {mlForecast.dataSufficiency.historyStartDate && mlForecast.dataSufficiency.historyEndDate
                      ? ` · ${mlForecast.dataSufficiency.historyStartDate} to ${mlForecast.dataSufficiency.historyEndDate}`
                      : ''}
                  </div>
                )}

                {mlForecast?.evaluation && (
                  <div className="summary-cards" style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(130px, 1fr))', gap: 10, marginTop: 10 }}>
                    <div className="summary-card">
                      <h4>Validation MAE</h4>
                      <p className="summary-value" style={{ fontSize: 15 }}>{money(mlForecast.evaluation.mae)}</p>
                      <span style={{ fontSize: 11, color: 'var(--text-muted)' }}>Baseline: {money(mlForecast.evaluation.baselineMae)}</span>
                    </div>
                    <div className="summary-card">
                      <h4>Validation RMSE</h4>
                      <p className="summary-value" style={{ fontSize: 15 }}>{money(mlForecast.evaluation.rmse)}</p>
                      <span style={{ fontSize: 11, color: 'var(--text-muted)' }}>Baseline: {money(mlForecast.evaluation.baselineRmse)}</span>
                    </div>
                    <div className="summary-card">
                      <h4>Validation WAPE</h4>
                      <p className="summary-value" style={{ fontSize: 15 }}>
                        {mlForecast.evaluation.wape != null ? percent(mlForecast.evaluation.wape) : '—'}
                      </p>
                      <span style={{ fontSize: 11, color: 'var(--text-muted)' }}>Unseen test error</span>
                    </div>
                    <div className="summary-card">
                      <h4>Forecast Bias</h4>
                      <p className="summary-value" style={{ fontSize: 15 }}>{money(mlForecast.evaluation.forecastBias)}</p>
                      <span style={{ fontSize: 11, color: 'var(--text-muted)' }}>
                        {mlForecast.evaluation.validationStartDate} to {mlForecast.evaluation.validationEndDate}
                      </span>
                    </div>
                  </div>
                )}
              </div>
              <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(min(100%, 260px), 1fr))', gap: 18, marginTop: 16 }}>
                <div>
                  <h4 style={{ fontSize: 13 }}>Top-selling products</h4>
                  {(sales?.topProducts || []).length === 0 ? (
                    <p className="no-anomalies">No product sales in this period.</p>
                  ) : (
                    <table className="data-table">
                      <thead>
                        <tr><th>Product</th><th>Units</th><th>Revenue</th><th>Share</th></tr>
                      </thead>
                      <tbody>
                        {sales.topProducts.map(item => (
                          <tr key={item.name}>
                            <td>{item.name}</td>
                            <td>{Number(item.quantity || 0)}</td>
                            <td>{money(item.revenue)}</td>
                            <td>{percent(item.sharePercent)}</td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  )}
                </div>
                <div>
                  <h4 style={{ fontSize: 13 }}>Branch comparison</h4>
                  {(sales?.branchComparison || []).length === 0 ? (
                    <p className="no-anomalies">No branch sales recorded.</p>
                  ) : (
                    <table className="data-table">
                      <thead><tr><th>Branch</th><th>Bills</th><th>Revenue</th></tr></thead>
                      <tbody>
                        {sales.branchComparison.map(row => (
                          <tr key={row.branchId}>
                            <td>{row.branchName}</td>
                            <td>{row.bills}</td>
                            <td>{money(row.revenue)}</td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  )}
                </div>
              </div>
              <InsightList insights={sales?.insights} emptyMessage="No sales insights yet." />
              <Confidence value={sales?.confidence} basis={sales?.confidenceBasis} />
            </SectionCard>

            <SectionCard title="Inventory Forecasting" subtitle="Depletion estimates from the last 30 days of stock movements" tag="Moving average">
              {!inventory?.sufficientData && (
                <p className="no-anomalies">Inventory history is limited; depletion estimates are indicative.</p>
              )}
              <div style={{ display: 'flex', gap: 12, flexWrap: 'wrap', marginBottom: 10 }}>
                <div className="summary-card" style={{ flex: '1 1 140px', minWidth: 0 }}>
                  <h4>Stock Value</h4>
                  <p className="summary-value">{money(inventory?.stockValue)}</p>
                </div>
                <div className="summary-card" style={{ flex: '1 1 140px', minWidth: 0 }}>
                  <h4>Low Stock</h4>
                  <p className="summary-value">{inventory?.lowStockCount ?? 0}</p>
                </div>
                <div className="summary-card" style={{ flex: '1 1 140px', minWidth: 0 }}>
                  <h4>Critical</h4>
                  <p className="summary-value">{inventory?.criticalCount ?? 0}</p>
                </div>
                <div className="summary-card" style={{ flex: '1 1 140px', minWidth: 0 }}>
                  <h4>Expiring ≤ 7 days</h4>
                  <p className="summary-value">{inventory?.expiringWithin7Days ?? 0}</p>
                </div>
              </div>
              {(inventory?.depletionForecast || []).length === 0 ? (
                <p className="no-anomalies">No item is projected to run down within the forecast window.</p>
              ) : (
                <div className="table-container">
                  <table className="data-table">
                    <thead>
                      <tr>
                        <th>Item</th><th>Current stock</th><th>Avg daily use</th><th>Days to depletion</th><th>Suggested reorder</th><th>Risk</th>
                      </tr>
                    </thead>
                    <tbody>
                      {inventory.depletionForecast.map((row, index) => (
                        <tr key={`${row.name}-${index}`}>
                          <td>{row.name}</td>
                          <td>{Number(row.currentStock || 0)} {row.unit}</td>
                          <td>{Number(row.averageDailyUsage || 0)} {row.unit}</td>
                          <td>{row.daysToDepletion != null ? `${row.daysToDepletion} days` : 'Stable'}</td>
                          <td>{Number(row.reorderQuantity || 0)} {row.unit}</td>
                          <td><span className={riskClass(row.risk)}>{row.risk}</span></td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              )}
              <InsightList insights={inventory?.insights} emptyMessage="No inventory observations yet." />
              <Confidence value={inventory?.confidence} basis={inventory?.confidenceBasis} />
            </SectionCard>

            <SectionCard title="Workforce Analytics" subtitle="Tasks and attendance from the selected period" tag="No unfair rankings">
              <div className="summary-cards" style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(140px, 1fr))', gap: 12 }}>
                <div className="summary-card"><h4>Completion rate</h4><p className="summary-value">{percent(workforce?.completionRate)}</p></div>
                <div className="summary-card"><h4>Completed</h4><p className="summary-value">{workforce?.completedTasks ?? 0}</p></div>
                <div className="summary-card"><h4>Overdue</h4><p className="summary-value">{workforce?.overdueTasks ?? 0}</p></div>
                <div className="summary-card"><h4>Attendance</h4><p className="summary-value">{percent(workforce?.attendanceRate)}</p></div>
                <div className="summary-card"><h4>Late arrivals</h4><p className="summary-value">{workforce?.lateArrivals ?? 0}</p></div>
                <div className="summary-card"><h4>Headcount</h4><p className="summary-value">{workforce?.headcount ?? 0}</p></div>
              </div>
              {!workforce?.sufficientData && (
                <p className="no-anomalies">Not enough task or attendance history for a reliable productivity read.</p>
              )}
              {(workforce?.branchComparison || []).length > 1 && (
                <div className="table-container" style={{ marginTop: 12 }}>
                  <table className="data-table">
                    <thead><tr><th>Branch</th><th>Tasks</th><th>Completion</th><th>Attendance</th></tr></thead>
                    <tbody>
                      {workforce.branchComparison.map(row => (
                        <tr key={row.branchId}>
                          <td>{row.branchName}</td>
                          <td>{row.tasks}</td>
                          <td>{percent(row.completionRate)}</td>
                          <td>{percent(row.attendanceRate)}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              )}
              {(workforce?.workerWorkload || []).length > 0 && (
                <details style={{ marginTop: 12 }}>
                  <summary style={{ cursor: 'pointer', fontSize: 13 }}>View workload with sample sizes</summary>
                  <table className="data-table" style={{ marginTop: 8 }}>
                    <thead><tr><th>Worker</th><th>Assigned</th><th>Completed</th><th>Completion</th><th>Note</th></tr></thead>
                    <tbody>
                      {workforce.workerWorkload.map(row => (
                        <tr key={row.workerId}>
                          <td>{row.name}</td>
                          <td>{row.assigned}</td>
                          <td>{row.completed}</td>
                          <td>{percent(row.completionRate)}</td>
                          <td style={{ fontSize: 11 }}>{row.note || '—'}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </details>
              )}
              <InsightList insights={workforce?.insights} emptyMessage="No workforce observations yet." />
              <Confidence value={workforce?.confidence} basis={workforce?.confidenceBasis} />
            </SectionCard>

            <SectionCard title="Expense Intelligence" subtitle="Spend by category versus the previous period" tag="Recorded expenses">
              <div style={{ height: 240 }}>
                <ResponsiveContainer width="100%" height="100%">
                  <BarChart data={expenseSeries}>
                    <CartesianGrid strokeDasharray="3 3" stroke="var(--border-subtle)" />
                    <XAxis dataKey="category" tick={{ fontSize: 10 }} />
                    <YAxis tick={{ fontSize: 10 }} />
                    <Tooltip formatter={(value) => money(value)} />
                    <Legend />
                    <Bar dataKey="amount" name="Current period" fill="#397F7D" />
                    <Bar dataKey="previous" name="Previous period" fill="#94A3B8" />
                  </BarChart>
                </ResponsiveContainer>
              </div>
              <InsightList insights={expenses?.insights} emptyMessage="No expense records for this period." />
            </SectionCard>

            <SectionCard
              title="Anomaly Detection"
              subtitle="Rule-based checks across sales, billing, stock, expenses and deliveries"
              tag={`${anomalies.length} open signal(s)`}
            >
              {anomalies.length === 0 ? (
                <p className="no-anomalies">No anomalies were detected from the recorded data in this period.</p>
              ) : (
                <div className="anomalies-list">
                  {anomalies.map((anomaly, index) => (
                    <div key={`${anomaly.type}-${index}`} className="anomaly-item">
                      <div style={{ display: 'flex', justifyContent: 'space-between', gap: 10, flexWrap: 'wrap' }}>
                        <div className="anomaly-type">{anomaly.type} · {anomaly.branchName || 'All branches'}</div>
                        <div className={`anomaly-severity ${severityClass(anomaly.severity)}`}>{anomaly.severity}</div>
                      </div>
                      <div className="anomaly-description">{anomaly.description}</div>
                      <div className="possible-causes">
                        <strong>Recommended action:</strong>
                        <p style={{ margin: '4px 0' }}>{anomaly.recommendedAction}</p>
                        <span style={{ fontSize: 11, color: 'var(--text-muted)' }}>
                          Detected {anomaly.detectedAt} · Review status: {anomaly.reviewStatus}
                        </span>
                      </div>
                    </div>
                  ))}
                </div>
              )}
            </SectionCard>

            <SectionCard title="Recommended Actions" subtitle="Prioritised next steps for the selected period" tag="Rule-based guidance">
              <div style={{ display: 'grid', gap: 10 }}>
                {(data.recommendedActions || []).map((action, index) => (
                  <div key={index} style={{ border: '1px solid var(--border-subtle)', borderRadius: 6, padding: 12 }}>
                    <div style={{ display: 'flex', justifyContent: 'space-between', gap: 10 }}>
                      <strong style={{ fontSize: 13 }}>{action.title}</strong>
                      <span className={`status-badge ${action.priority === 'HIGH' ? 'inactive' : action.priority === 'MEDIUM' ? 'pending' : 'active'}`}>
                        {action.priority}
                      </span>
                    </div>
                    <p style={{ margin: '6px 0 0', fontSize: 13, color: 'var(--text-secondary)' }}>{action.action}</p>
                    <span style={{ fontSize: 11, color: 'var(--text-muted)' }}>{action.area}</span>
                  </div>
                ))}
              </div>
            </SectionCard>
          </div>

          <div className="demo-notice" style={{ marginTop: 24, padding: '16px 20px', borderRadius: 'var(--radius-md)', background: 'var(--bg-surface)', border: '1px solid var(--border-subtle)' }}>
            <p style={{ margin: 0, fontSize: 13, color: 'var(--text-secondary)', lineHeight: 1.6 }}>
              <strong style={{ color: 'var(--text-primary)' }}>Method:</strong> {data.method}. {data.forecastNotice}
              Actual measurements are labelled separately from forecasts. Confidence reflects how much history is available,
              not a machine-learning model score.
            </p>
          </div>
        </>
      )}
    </AppShell>
  );
}

export default AiInsights;
