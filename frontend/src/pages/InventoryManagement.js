import React, { useState, useEffect } from 'react';
import { useNavigate } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';
import { inventoryAPI, branchAPI } from '../services/api';
import AppShell from '../components/AppShell';
import './Dashboard.css';

function InventoryManagement() {
  const { user } = useAuth();
  const navigate = useNavigate();
  const [inventory, setInventory] = useState([]);
  const [branches, setBranches] = useState([]);
  const [selectedBranch, setSelectedBranch] = useState(user?.branchId ? String(user.branchId) : '');
  const [loading, setLoading] = useState(true);
  const [showModal, setShowModal] = useState(false);
  const [editingItem, setEditingItem] = useState(null);
  const [activeTab, setActiveTab] = useState('inventory');
  const [transactions, setTransactions] = useState([]);
  const [loadingTx, setLoadingTx] = useState(false);
  const [searchTerm, setSearchTerm] = useState('');
  const [categoryFilter, setCategoryFilter] = useState('');
  const [stockFilter, setStockFilter] = useState('');
  const [formData, setFormData] = useState({
    name: '',
    sku: '',
    category: 'FINISHED_GOOD',
    price: '',
    purchasePrice: '',
    quantity: '',
    unit: 'units',
    minimumStockLevel: '10',
    maximumStockLevel: '',
    batchNumber: '',
    expiryDate: '',
    supplier: '',
    branchId: ''
  });

  useEffect(() => {
    if (user?.role === 'OWNER') {
      fetchBranches();
    }
    fetchInventory();
    if (activeTab === 'transactions') {
      fetchTransactions();
    }
  }, [selectedBranch, user, activeTab]);

  const fetchTransactions = async () => {
    setLoadingTx(true);
    try {
      const branchId = selectedBranch || user?.branchId || '';
      const response = await inventoryAPI.getTransactions(branchId);
      setTransactions(response.data || []);
    } catch (error) {
      console.error('Error fetching inventory transactions:', error);
    } finally {
      setLoadingTx(false);
    }
  };

  const fetchInventory = async () => {
    try {
      const branchId = selectedBranch || user?.branchId || '';
      const response = await inventoryAPI.getByBranch(branchId);
      setInventory(response.data || []);
    } catch (error) {
      console.error('Error fetching inventory:', error);
      alert('Failed to fetch inventory');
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
    setEditingItem(null);
    setFormData({
      name: '',
      sku: '',
      category: 'FINISHED_GOOD',
      price: '',
      purchasePrice: '',
      quantity: '',
      unit: 'units',
      minimumStockLevel: '10',
      maximumStockLevel: '',
      batchNumber: '',
      expiryDate: '',
      supplier: '',
      branchId: selectedBranch || user?.branchId || (branches[0]?.id ? String(branches[0].id) : '')
    });
    setShowModal(true);
  };

  const handleEdit = (item) => {
    setEditingItem(item);
    setFormData({
      name: item.name || '',
      sku: item.sku || '',
      category: item.category || 'FINISHED_GOOD',
      price: item.price !== undefined && item.price !== null ? String(item.price) : '',
      purchasePrice: item.purchasePrice !== undefined && item.purchasePrice !== null ? String(item.purchasePrice) : '',
      quantity: item.quantity !== undefined && item.quantity !== null ? String(item.quantity) : '',
      unit: item.unit || 'units',
      minimumStockLevel: item.minimumStockLevel !== undefined && item.minimumStockLevel !== null ? String(item.minimumStockLevel) : '10',
      maximumStockLevel: item.maximumStockLevel !== undefined && item.maximumStockLevel !== null ? String(item.maximumStockLevel) : '',
      batchNumber: item.batchNumber || '',
      expiryDate: item.expiryDate || '',
      supplier: item.supplier || '',
      branchId: item.branch?.id ? String(item.branch.id) : (selectedBranch || user?.branchId || '')
    });
    setShowModal(true);
  };

  const handleDelete = async (itemId) => {
    if (window.confirm('Are you sure you want to delete this inventory item?')) {
      try {
        await inventoryAPI.delete(itemId);
        alert('Inventory item deleted successfully');
        fetchInventory();
      } catch (error) {
        console.error('Error deleting inventory item:', error);
        alert('Failed to delete inventory item');
      }
    }
  };

  const handleStockUpdate = async (itemId, quantityChange) => {
    try {
      await inventoryAPI.updateStock(itemId, { quantityChange });
      alert('Stock updated successfully');
      fetchInventory();
    } catch (error) {
      console.error('Error updating stock:', error);
      alert('Failed to update stock');
    }
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    try {
      const targetBranchId = parseInt(formData.branchId || selectedBranch || user?.branchId || branches[0]?.id, 10);
      const inventoryData = {
        name: formData.name,
        sku: formData.sku || null,
        category: formData.category,
        price: parseFloat(formData.price) || 0,
        purchasePrice: parseFloat(formData.purchasePrice) || 0,
        quantity: parseFloat(formData.quantity) || 0,
        unit: formData.unit,
        minimumStockLevel: parseFloat(formData.minimumStockLevel) || 0,
        maximumStockLevel: formData.maximumStockLevel ? parseFloat(formData.maximumStockLevel) : null,
        batchNumber: formData.batchNumber || null,
        expiryDate: formData.expiryDate || null,
        supplier: formData.supplier,
        branchId: targetBranchId
      };

      if (editingItem) {
        await inventoryAPI.update(editingItem.id, inventoryData);
        alert('Inventory item updated successfully');
      } else {
        await inventoryAPI.create(inventoryData);
        alert('Inventory item created successfully');
      }
      setShowModal(false);
      fetchInventory();
    } catch (error) {
      console.error('Error saving inventory item:', error);
      alert('Failed to save inventory item');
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

  const getStockStatus = (item) => {
    const quantity = parseFloat(item.quantity);
    const minimum = parseFloat(item.minimumStockLevel);
    
    if (quantity === 0) return { status: 'CRITICAL', color: 'critical' };
    if (quantity <= minimum) return { status: 'LOW STOCK', color: 'low-stock' };
    return { status: 'NORMAL', color: 'normal' };
  };

  if (loading) {
    return (
      <AppShell pageTitle="Inventory Logistics">
        <div className="loading">Loading inventory...</div>
      </AppShell>
    );
  }

  const dashboardPath = user?.role === 'OWNER' ? '/owner-dashboard' : '/admin-dashboard';

  const filteredInventory = inventory.filter(item => {
    const matchesSearch = !searchTerm.trim() ||
      (item.name || '').toLowerCase().includes(searchTerm.toLowerCase()) ||
      (item.sku || '').toLowerCase().includes(searchTerm.toLowerCase()) ||
      (item.supplier || '').toLowerCase().includes(searchTerm.toLowerCase()) ||
      (item.batchNumber || '').toLowerCase().includes(searchTerm.toLowerCase());
    const matchesCategory = !categoryFilter || item.category === categoryFilter;
    const status = getStockStatus(item).status;
    const matchesStock = !stockFilter ||
      (stockFilter === 'LOW' && status === 'LOW STOCK') ||
      (stockFilter === 'CRITICAL' && status === 'CRITICAL') ||
      (stockFilter === 'NORMAL' && status === 'NORMAL');
    return matchesSearch && matchesCategory && matchesStock;
  });

  const totalValuation = filteredInventory.reduce((sum, item) => {
    const qty = Number(item.quantity || 0);
    const unitCost = Number(item.purchasePrice || item.price || 0);
    return sum + qty * unitCost;
  }, 0);
  const lowStockCount = inventory.filter(i => {
    const q = Number(i.quantity || 0);
    const m = Number(i.minimumStockLevel || 0);
    return q > 0 && q <= m;
  }).length;
  const criticalCount = inventory.filter(i => Number(i.quantity || 0) === 0).length;

  return (
    <AppShell pageTitle="Inventory Logistics">
      <div className="dashboard-header">
            <div>
              <h2>Inventory Management</h2>
              <p className="subtitle">Track stock levels, valuation, batch expiry, and stock movements across branches.</p>
            </div>
            <div className="header-actions-group">
              <button onClick={() => navigate(dashboardPath)} className="btn btn-secondary">Back to Dashboard</button>
              {(user?.role === 'ADMIN' || user?.role === 'OWNER') && (
                <button onClick={handleCreate} className="btn btn-primary">+ Add Inventory Item</button>
              )}
            </div>
          </div>

          <div className="sales-summary">
            <div className="summary-card">
              <h3>Tracked Items</h3>
              <p className="summary-value">{filteredInventory.length}</p>
              <span className="summary-sub">of {inventory.length} total SKUs</span>
            </div>
            <div className="summary-card">
              <h3>Stock Valuation</h3>
              <p className="summary-value">₹{totalValuation.toLocaleString('en-IN', { maximumFractionDigits: 0 })}</p>
              <span className="summary-sub">Based on cost / unit price</span>
            </div>
            <div className="summary-card">
              <h3>Low Stock Alerts</h3>
              <p className="summary-value" style={{ color: 'var(--warning)' }}>{lowStockCount}</p>
              <span className="summary-sub">At or below minimum level</span>
            </div>
            <div className="summary-card">
              <h3>Critical / Out of Stock</h3>
              <p className="summary-value" style={{ color: 'var(--danger)' }}>{criticalCount}</p>
              <span className="summary-sub">Zero available quantity</span>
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
              <label>Search</label>
              <input
                type="search"
                value={searchTerm}
                onChange={(e) => setSearchTerm(e.target.value)}
                placeholder="Product, SKU, batch, supplier..."
              />
            </div>
            <div className="filter-group">
              <label>Category</label>
              <select value={categoryFilter} onChange={(e) => setCategoryFilter(e.target.value)}>
                <option value="">All Categories</option>
                <option value="FINISHED_GOOD">Finished Good</option>
                <option value="RAW_MATERIAL">Raw Material</option>
                <option value="PRODUCT">Product</option>
                <option value="SUPPLY">Supply</option>
              </select>
            </div>
            <div className="filter-group">
              <label>Stock Status</label>
              <select value={stockFilter} onChange={(e) => setStockFilter(e.target.value)}>
                <option value="">All Statuses</option>
                <option value="NORMAL">Normal</option>
                <option value="LOW">Low Stock</option>
                <option value="CRITICAL">Critical (Zero)</option>
              </select>
            </div>
          </div>

          <div style={{ display: 'flex', gap: '8px', marginBottom: '16px', borderBottom: '1px solid var(--border-subtle)', paddingBottom: '10px' }}>
            <button
              type="button"
              onClick={() => setActiveTab('inventory')}
              className={`btn btn-sm ${activeTab === 'inventory' ? 'btn-primary' : 'btn-secondary'}`}
            >
              Current Stock ({inventory.length})
            </button>
            <button
              type="button"
              onClick={() => setActiveTab('transactions')}
              className={`btn btn-sm ${activeTab === 'transactions' ? 'btn-primary' : 'btn-secondary'}`}
            >
              Stock Movement History {transactions.length > 0 ? `(${transactions.length})` : ''}
            </button>
          </div>

          {activeTab === 'inventory' ? (
            <>
              <div className="table-container">
                <table className="data-table">
                  <thead>
                    <tr>
                      <th>Product & SKU</th>
                      <th>Category</th>
                      <th>Branch</th>
                      <th>Price / Cost</th>
                      <th>Quantity</th>
                      <th>Min / Max</th>
                      <th>Valuation</th>
                      <th>Supplier & Expiry</th>
                      <th>Status</th>
                      <th>Actions</th>
                    </tr>
                  </thead>
                  <tbody>
                    {filteredInventory.map(item => {
                      const stockStatus = getStockStatus(item);
                      const valuation = Number(item.quantity || 0) * Number(item.purchasePrice || item.price || 0);
                      return (
                        <tr key={item.id}>
                          <td>
                            <strong>{item.name}</strong>
                            <div style={{ fontSize: '12px', color: 'var(--text-muted)', fontFamily: 'monospace' }}>
                              {item.sku ? `SKU: ${item.sku}` : 'No SKU'}
                              {item.batchNumber ? ` · Batch: ${item.batchNumber}` : ''}
                            </div>
                          </td>
                          <td>{item.category}</td>
                          <td>{item.branch?.name || '—'}</td>
                          <td>
                            <div>₹{Number(item.price || 0).toFixed(2)}</div>
                            {item.purchasePrice > 0 && (
                              <div style={{ fontSize: '12px', color: 'var(--text-muted)' }}>
                                Cost: ₹{Number(item.purchasePrice).toFixed(2)}
                              </div>
                            )}
                          </td>
                          <td>
                            <strong>{item.quantity}</strong> {item.unit}
                          </td>
                          <td>
                            {item.minimumStockLevel} / {item.maximumStockLevel || '—'}
                          </td>
                          <td>₹{valuation.toLocaleString('en-IN', { maximumFractionDigits: 2 })}</td>
                          <td>
                            <div>{item.supplier || '—'}</div>
                            {item.expiryDate && (
                              <div style={{ fontSize: '12px', color: 'var(--text-muted)' }}>
                                Exp: {item.expiryDate}
                              </div>
                            )}
                          </td>
                          <td>
                            <span className={`status-badge ${stockStatus.color}`}>
                              {stockStatus.status}
                            </span>
                          </td>
                          <td>
                            {(user?.role === 'ADMIN' || user?.role === 'OWNER') && (
                              <div className="table-actions">
                                <button 
                                  onClick={() => handleStockUpdate(item.id, 10)}
                                  className="btn btn-sm btn-success"
                                  title="Add Stock"
                                >
                                  +10
                                </button>
                                <button 
                                  onClick={() => handleStockUpdate(item.id, -10)}
                                  className="btn btn-sm btn-warning"
                                  title="Remove Stock"
                                >
                                  -10
                                </button>
                                <button onClick={() => handleEdit(item)} className="btn btn-sm btn-secondary">Edit</button>
                                <button onClick={() => handleDelete(item.id)} className="btn btn-sm btn-danger">Delete</button>
                              </div>
                            )}
                          </td>
                        </tr>
                      );
                    })}
                  </tbody>
                </table>
              </div>

              {filteredInventory.length === 0 && (
                <div className="empty-state">
                  <p>No inventory items found matching your filters.</p>
                </div>
              )}
            </>
          ) : (
            <div className="table-container">
              {loadingTx ? (
                <div style={{ padding: '24px', textAlign: 'center', color: 'var(--text-muted)' }}>Loading stock transactions...</div>
              ) : transactions.length === 0 ? (
                <div className="empty-state">
                  <p>No stock movement transactions recorded yet.</p>
                </div>
              ) : (
                <table className="data-table">
                  <thead>
                    <tr>
                      <th>Transaction ID</th>
                      <th>Date & Time</th>
                      <th>Product</th>
                      <th>Type</th>
                      <th>Quantity Changed</th>
                      <th>Stock Before</th>
                      <th>Stock After</th>
                      <th>Audit Notes</th>
                    </tr>
                  </thead>
                  <tbody>
                    {transactions.map(tx => (
                      <tr key={tx.id}>
                        <td>#{tx.id}</td>
                        <td style={{ fontSize: '12px' }}>
                          {tx.createdAt ? new Date(tx.createdAt).toLocaleString() : '—'}
                        </td>
                        <td><strong>{tx.inventory?.name || 'Item #' + tx.inventory?.id}</strong></td>
                        <td>
                          <span className={`badge ${tx.transactionType === 'ADD' ? 'badge-success' : tx.transactionType === 'REMOVE' ? 'badge-warning' : 'badge-info'}`}>
                            {tx.transactionType}
                          </span>
                        </td>
                        <td><strong>{tx.quantity}</strong></td>
                        <td>{tx.previousQuantity != null ? tx.previousQuantity : '—'}</td>
                        <td>{tx.newQuantity != null ? tx.newQuantity : '—'}</td>
                        <td style={{ fontSize: '12px', color: 'var(--text-muted)' }}>{tx.notes || '—'}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              )}
            </div>
          )}

          {showModal && (user?.role === 'ADMIN' || user?.role === 'OWNER') && (
            <div className="modal">
              <div className="modal-content">
                <div className="modal-header">
                  <h3>{editingItem ? 'Edit Inventory Item' : 'Add Inventory Item'}</h3>
                  <button onClick={() => setShowModal(false)} className="close-button">&times;</button>
                </div>
                <form onSubmit={handleSubmit}>
                  <div className="form-group">
                    <label>Name *</label>
                    <input
                      type="text"
                      name="name"
                      value={formData.name}
                      onChange={handleInputChange}
                      placeholder="e.g., Bread Sliced 400g"
                      required
                    />
                  </div>
                  <div className="form-group">
                    <label>SKU / Barcode</label>
                    <input
                      type="text"
                      name="sku"
                      value={formData.sku}
                      onChange={handleInputChange}
                      placeholder="e.g., SKU-BRD-001"
                    />
                  </div>
                  <div className="form-group">
                    <label>Category *</label>
                    <select
                      name="category"
                      value={formData.category}
                      onChange={handleInputChange}
                      required
                    >
                      <option value="PRODUCT">Product</option>
                      <option value="RAW_MATERIAL">Raw Material</option>
                      <option value="FINISHED_GOOD">Finished Good</option>
                      <option value="SUPPLY">Supply</option>
                    </select>
                  </div>
                  <div className="form-group">
                    <label>Selling Price (₹) *</label>
                    <input
                      type="number"
                      name="price"
                      value={formData.price}
                      onChange={handleInputChange}
                      step="0.01"
                      min="0"
                      placeholder="0.00"
                      required
                    />
                  </div>
                  <div className="form-group">
                    <label>Purchase / Cost Price (₹)</label>
                    <input
                      type="number"
                      name="purchasePrice"
                      value={formData.purchasePrice}
                      onChange={handleInputChange}
                      step="0.01"
                      min="0"
                      placeholder="0.00"
                    />
                  </div>
                  <div className="form-group">
                    <label>Quantity *</label>
                    <input
                      type="number"
                      name="quantity"
                      value={formData.quantity}
                      onChange={handleInputChange}
                      step="0.01"
                      required
                    />
                  </div>
                  <div className="form-group">
                    <label>Unit *</label>
                    <input
                      type="text"
                      name="unit"
                      value={formData.unit}
                      onChange={handleInputChange}
                      required
                      placeholder="e.g., kg, liters, units"
                    />
                  </div>
                  <div className="form-group">
                    <label>Minimum Stock Level *</label>
                    <input
                      type="number"
                      name="minimumStockLevel"
                      value={formData.minimumStockLevel}
                      onChange={handleInputChange}
                      step="0.01"
                      required
                    />
                  </div>
                  <div className="form-group">
                    <label>Maximum Stock Level</label>
                    <input
                      type="number"
                      name="maximumStockLevel"
                      value={formData.maximumStockLevel}
                      onChange={handleInputChange}
                      step="0.01"
                      placeholder="Optional"
                    />
                  </div>
                  <div className="form-group">
                    <label>Batch Number</label>
                    <input
                      type="text"
                      name="batchNumber"
                      value={formData.batchNumber}
                      onChange={handleInputChange}
                      placeholder="Optional"
                    />
                  </div>
                  <div className="form-group">
                    <label>Expiry Date</label>
                    <input
                      type="date"
                      name="expiryDate"
                      value={formData.expiryDate}
                      onChange={handleInputChange}
                    />
                  </div>
                  <div className="form-group">
                    <label>Supplier</label>
                    <input
                      type="text"
                      name="supplier"
                      value={formData.supplier}
                      onChange={handleInputChange}
                    />
                  </div>
                  {user?.role === 'OWNER' && !editingItem && branches.length > 0 && (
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
                  <div className="form-actions">
                    <button type="button" onClick={() => setShowModal(false)} className="btn btn-secondary">Cancel</button>
                    <button type="submit" className="btn btn-primary">
                      {editingItem ? 'Update Item' : 'Create Item'}
                    </button>
                  </div>
                </form>
              </div>
            </div>
          )}
    </AppShell>
  );
}

export default InventoryManagement;
