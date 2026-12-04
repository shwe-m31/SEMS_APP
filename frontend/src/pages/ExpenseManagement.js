import React, { useState, useEffect } from 'react';
import { useNavigate } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';
import { expenseAPI, branchAPI } from '../services/api';
import AppShell from '../components/AppShell';
import './Dashboard.css';

function ExpenseManagement() {
  const { user } = useAuth();
  const navigate = useNavigate();
  const [expenses, setExpenses] = useState([]);
  const [branches, setBranches] = useState([]);
  const [selectedBranch, setSelectedBranch] = useState(user?.branchId ? String(user.branchId) : '');
  const [loading, setLoading] = useState(true);
  const [showModal, setShowModal] = useState(false);
  const [editingExpense, setEditingExpense] = useState(null);
  const [categoryFilter, setCategoryFilter] = useState('');
  const [fromDate, setFromDate] = useState('');
  const [toDate, setToDate] = useState('');
  const [searchTerm, setSearchTerm] = useState('');
  const [formData, setFormData] = useState({
    branchId: '',
    category: 'RENT',
    amount: '',
    description: '',
    expenseDate: new Date().toISOString().split('T')[0]
  });

  useEffect(() => {
    if (user?.role === 'OWNER') {
      fetchBranches();
    }
    fetchExpenses();
  }, [selectedBranch, user]);

  const fetchExpenses = async () => {
    try {
      const branchId = selectedBranch || user?.branchId || '';
      const response = await expenseAPI.getByBranch(branchId);
      setExpenses(response.data || []);
    } catch (error) {
      console.error('Error fetching expenses:', error);
      alert('Failed to fetch expenses');
    } finally {
      setLoading(false);
    }
  };

  const fetchBranches = async () => {
    try {
      const response = await branchAPI.getAll();
      setBranches(response.data);
    } catch (error) {
      console.error('Error fetching branches:', error);
    }
  };


  const handleCreate = () => {
    setEditingExpense(null);
    setFormData({
      branchId: selectedBranch || user?.branchId || (branches[0]?.id ? String(branches[0].id) : ''),
      category: 'RENT',
      amount: '',
      description: '',
      expenseDate: new Date().toISOString().split('T')[0]
    });
    setShowModal(true);
  };

  const handleEdit = (expense) => {
    setEditingExpense(expense);
    setFormData({
      branchId: expense.branch?.id ? String(expense.branch.id) : (selectedBranch || user?.branchId || ''),
      category: expense.category,
      amount: expense.amount,
      description: expense.description,
      expenseDate: expense.expenseDate
    });
    setShowModal(true);
  };

  const handleDelete = async (expenseId) => {
    if (window.confirm('Are you sure you want to delete this expense?')) {
      try {
        await expenseAPI.delete(expenseId);
        alert('Expense deleted successfully');
        fetchExpenses();
      } catch (error) {
        console.error('Error deleting expense:', error);
        alert('Failed to delete expense');
      }
    }
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    try {
      const targetBranchId = parseInt(formData.branchId || selectedBranch || user?.branchId || branches[0]?.id, 10);
      const expenseData = {
        category: formData.category,
        amount: parseFloat(formData.amount),
        description: formData.description,
        expenseDate: formData.expenseDate,
        branchId: targetBranchId
      };

      if (editingExpense) {
        await expenseAPI.update(editingExpense.id, expenseData);
        alert('Expense updated successfully');
      } else {
        await expenseAPI.create(expenseData);
        alert('Expense created successfully');
      }
      setShowModal(false);
      fetchExpenses();
    } catch (error) {
      console.error('Error saving expense:', error);
      alert('Failed to save expense');
    }
  };

  const handleInputChange = (e) => {
    setFormData({
      ...formData,
      [e.target.name]: e.target.value
    });
  };

  const handleBranchChange = (e) => {
    setSelectedBranch(e.target.value);
  };

  const getCategoryColor = (category) => {
    switch (category) {
      case 'OPERATIONAL': return 'operational';
      case 'SALARY': return 'salary';
      case 'MAINTENANCE': return 'maintenance';
      case 'UTILITIES': return 'utilities';
      case 'RENT': return 'rent';
      case 'OTHER': return 'other';
      default: return '';
    }
  };

  if (loading) {
    return (
      <AppShell pageTitle="Expense Ledger">
        <div className="loading">Loading expenses...</div>
      </AppShell>
    );
  }

  const dashboardPath = user?.role === 'OWNER' ? '/owner-dashboard' : '/admin-dashboard';

  const filteredExpenses = expenses.filter(exp => {
    const matchesCategory = !categoryFilter || exp.category === categoryFilter;
    const matchesFrom = !fromDate || (exp.expenseDate && exp.expenseDate >= fromDate);
    const matchesTo = !toDate || (exp.expenseDate && exp.expenseDate <= toDate);
    const matchesSearch = !searchTerm.trim() ||
      (exp.description || '').toLowerCase().includes(searchTerm.toLowerCase()) ||
      (exp.category || '').toLowerCase().includes(searchTerm.toLowerCase()) ||
      (exp.branch?.name || '').toLowerCase().includes(searchTerm.toLowerCase());
    return matchesCategory && matchesFrom && matchesTo && matchesSearch;
  });

  const totalAmount = filteredExpenses.reduce((sum, e) => sum + Number(e.amount || 0), 0);
  const avgAmount = filteredExpenses.length > 0 ? totalAmount / filteredExpenses.length : 0;
  const categoryTotals = filteredExpenses.reduce((acc, e) => {
    acc[e.category] = (acc[e.category] || 0) + Number(e.amount || 0);
    return acc;
  }, {});
  const topCategoryEntry = Object.entries(categoryTotals).sort((a, b) => b[1] - a[1])[0];

  return (
    <AppShell pageTitle="Expense Ledger">
      <div className="dashboard-header">
            <div>
              <h2>Expense Management</h2>
              <p className="subtitle">Track operating expenses, category breakdowns, and branch-level cost summaries.</p>
            </div>
            <div className="header-actions-group">
              <button onClick={() => navigate(dashboardPath)} className="btn btn-secondary">Back to Dashboard</button>
              <button onClick={handleCreate} className="btn btn-primary">+ Add Expense</button>
            </div>
          </div>

          <div className="sales-summary">
            <div className="summary-card">
              <h3>Total Expenses</h3>
              <p className="summary-value">₹{totalAmount.toLocaleString('en-IN', { maximumFractionDigits: 2 })}</p>
              <span className="summary-sub">{filteredExpenses.length} matching entries</span>
            </div>
            <div className="summary-card">
              <h3>Average Expense</h3>
              <p className="summary-value">₹{avgAmount.toLocaleString('en-IN', { maximumFractionDigits: 2 })}</p>
              <span className="summary-sub">Per recorded voucher</span>
            </div>
            <div className="summary-card">
              <h3>Top Expense Category</h3>
              <p className="summary-value" style={{ fontSize: 20 }}>{topCategoryEntry ? topCategoryEntry[0] : '—'}</p>
              <span className="summary-sub">
                {topCategoryEntry ? `₹${topCategoryEntry[1].toLocaleString('en-IN', { maximumFractionDigits: 0 })}` : 'No expenses recorded'}
              </span>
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
              <label>Category</label>
              <select value={categoryFilter} onChange={(e) => setCategoryFilter(e.target.value)}>
                <option value="">All Categories</option>
                <option value="RENT">Rent</option>
                <option value="ELECTRICITY">Electricity</option>
                <option value="WATER">Water</option>
                <option value="SALARY">Employee Salaries</option>
                <option value="RAW_MATERIALS">Raw Materials</option>
                <option value="INVENTORY">Inventory Purchase</option>
                <option value="TRANSPORT">Transportation</option>
                <option value="MAINTENANCE">Maintenance</option>
                <option value="PACKAGING">Packaging</option>
                <option value="MARKETING">Marketing</option>
                <option value="OTHER">Other Operational</option>
              </select>
            </div>
            <div className="filter-group">
              <label>From</label>
              <input type="date" value={fromDate} max={toDate || undefined} onChange={(e) => setFromDate(e.target.value)} />
            </div>
            <div className="filter-group">
              <label>To</label>
              <input type="date" value={toDate} min={fromDate || undefined} onChange={(e) => setToDate(e.target.value)} />
            </div>
            <div className="filter-group">
              <label>Search</label>
              <input
                type="search"
                value={searchTerm}
                onChange={(e) => setSearchTerm(e.target.value)}
                placeholder="Description or category..."
              />
            </div>
          </div>

          <div className="table-container">
            <table className="data-table">
              <thead>
                <tr>
                  <th>ID</th>
                  <th>Branch</th>
                  <th>Category</th>
                  <th>Amount</th>
                  <th>Date</th>
                  <th>Description</th>
                  <th>Actions</th>
                </tr>
              </thead>
              <tbody>
                {filteredExpenses.map(expense => (
                  <tr key={expense.id}>
                    <td><span className="code-pill">#{expense.id}</span></td>
                    <td>{expense.branch?.name || '—'}</td>
                    <td>
                      <span className={`category-badge ${getCategoryColor(expense.category)}`}>
                        {expense.category}
                      </span>
                    </td>
                    <td><strong>₹{Number(expense.amount || 0).toFixed(2)}</strong></td>
                    <td>{expense.expenseDate ? new Date(expense.expenseDate).toLocaleDateString() : '—'}</td>
                    <td>{expense.description || '—'}</td>
                    <td>
                      <div className="table-actions">
                        <button onClick={() => handleEdit(expense)} className="btn btn-sm btn-secondary">Edit</button>
                        <button onClick={() => handleDelete(expense.id)} className="btn btn-sm btn-danger">Delete</button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>

          {filteredExpenses.length === 0 && (
            <div className="empty-state">
              <p>No expenses found matching your filters.</p>
            </div>
          )}

          {showModal && (
            <div className="modal">
              <div className="modal-content">
                <div className="modal-header">
                  <h3>{editingExpense ? 'Edit Expense' : 'Add Expense'}</h3>
                  <button onClick={() => setShowModal(false)} className="close-button">&times;</button>
                </div>
                <form onSubmit={handleSubmit}>
                  {user?.role === 'OWNER' && !editingExpense && branches.length > 0 && (
                    <div className="form-group">
                      <label>Branch *</label>
                      <select
                        name="branchId"
                        value={formData.branchId}
                        onChange={handleInputChange}
                        required
                      >
                        {branches.map(b => (
                          <option key={b.id} value={b.id}>{b.name}</option>
                        ))}
                      </select>
                    </div>
                  )}
                  <div className="form-group">
                    <label>Category *</label>
                    <select
                      name="category"
                      value={formData.category}
                      onChange={handleInputChange}
                      required
                    >
                      <option value="RENT">Rent</option>
                      <option value="ELECTRICITY">Electricity</option>
                      <option value="WATER">Water</option>
                      <option value="SALARY">Employee Salaries</option>
                      <option value="RAW_MATERIALS">Raw Materials</option>
                      <option value="INVENTORY">Inventory Purchase</option>
                      <option value="TRANSPORT">Transportation</option>
                      <option value="MAINTENANCE">Maintenance</option>
                      <option value="PACKAGING">Packaging</option>
                      <option value="MARKETING">Marketing</option>
                      <option value="OTHER">Other Operational</option>
                    </select>
                  </div>
                  <div className="form-group">
                    <label>Amount (₹) *</label>
                    <input
                      type="number"
                      name="amount"
                      value={formData.amount}
                      onChange={handleInputChange}
                      step="0.01"
                      min="0"
                      required
                    />
                  </div>
                  <div className="form-group">
                    <label>Date *</label>
                    <input
                      type="date"
                      name="expenseDate"
                      value={formData.expenseDate}
                      onChange={handleInputChange}
                      required
                    />
                  </div>
                  <div className="form-group">
                    <label>Description</label>
                    <textarea
                      name="description"
                      value={formData.description}
                      onChange={handleInputChange}
                      rows="3"
                    />
                  </div>
                  <div className="form-actions">
                    <button type="button" onClick={() => setShowModal(false)} className="btn btn-secondary">Cancel</button>
                    <button type="submit" className="btn btn-primary">
                      {editingExpense ? 'Update Expense' : 'Add Expense'}
                    </button>
                  </div>
                </form>
              </div>
            </div>
          )}
    </AppShell>
  );
}

export default ExpenseManagement;
