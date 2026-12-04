import React, { useState, useEffect } from 'react';
import { useNavigate } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';
import { billingAPI, inventoryAPI, branchAPI, workerAPI } from '../services/api';
import AppShell from '../components/AppShell';
import './Dashboard.css';

function BillingManagement() {
  const { user } = useAuth();
  const navigate = useNavigate();
  const [bills, setBills] = useState([]);
  const [inventory, setInventory] = useState([]);
  const [workers, setWorkers] = useState([]);
  const [branches, setBranches] = useState([]);
  const [selectedBranch, setSelectedBranch] = useState(user?.branchId ? String(user.branchId) : '');
  const [loading, setLoading] = useState(true);
  const [showModal, setShowModal] = useState(false);
  const [formData, setFormData] = useState({
    customerName: '',
    customerPhone: '',
    assistedByWorkerId: '',
    discount: '0',
    tax: '0',
    paymentMethod: 'CASH',
    items: []
  });

  useEffect(() => {
    if (user?.role === 'OWNER') {
      fetchBranches();
    }
    fetchBills();
    fetchInventory();
    fetchWorkers();
  }, [selectedBranch, user]);

  const fetchWorkers = async () => {
    try {
      const branchId = selectedBranch || user?.branchId;
      if (branchId) {
        const response = await workerAPI.getByBranch(branchId);
        setWorkers(response.data || []);
      }
    } catch (error) {
      console.error('Error fetching workers:', error);
    }
  };

  const fetchBills = async () => {
    try {
      const branchId = selectedBranch || user?.branchId;
      const response = await billingAPI.getByBranch(branchId);
      setBills(response.data);
    } catch (error) {
      console.error('Error fetching bills:', error);
      alert('Failed to fetch bills');
    } finally {
      setLoading(false);
    }
  };

  const fetchInventory = async () => {
    try {
      const branchId = selectedBranch || user?.branchId;
      const response = await inventoryAPI.getByBranch(branchId);
      setInventory(response.data);
    } catch (error) {
      console.error('Error fetching inventory:', error);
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
    setFormData({
      customerName: '',
      discount: '0',
      tax: '0',
      paymentMethod: 'CASH',
      items: []
    });
    setShowModal(true);
  };

  const handleDelete = async (billId) => {
    if (window.confirm('Are you sure you want to delete this bill?')) {
      try {
        await billingAPI.delete(billId);
        alert('Bill deleted successfully');
        fetchBills();
      } catch (error) {
        console.error('Error deleting bill:', error);
        alert('Failed to delete bill');
      }
    }
  };

  const handleAddItem = () => {
    setFormData({
      ...formData,
      items: [...formData.items, { productName: '', quantity: '1', price: '0', inventoryId: '' }]
    });
  };

  const handleRemoveItem = (index) => {
    const newItems = formData.items.filter((_, i) => i !== index);
    setFormData({ ...formData, items: newItems });
  };

  const handleItemChange = (index, field, value) => {
    const newItems = [...formData.items];
    newItems[index][field] = value;
    setFormData({ ...formData, items: newItems });
  };

  const handleSelectInventoryItem = (index, inventoryItem) => {
    const newItems = [...formData.items];
    newItems[index].productName = inventoryItem.name;
    newItems[index].inventoryId = inventoryItem.id;
    newItems[index].price = inventoryItem.price !== undefined && inventoryItem.price !== null ? inventoryItem.price : 0;
    setFormData({ ...formData, items: newItems });
  };

  const calculateTotal = () => {
    const subtotal = formData.items.reduce((sum, item) => 
      sum + (parseFloat(item.quantity || 0) * parseFloat(item.price || 0)), 0
    );
    const discount = parseFloat(formData.discount) || 0;
    const tax = parseFloat(formData.tax) || 0;
    return Math.max(0, subtotal - discount + tax);
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    try {
      const billData = {
        customerName: formData.customerName,
        customerPhone: formData.customerPhone || null,
        assistedByWorkerId: formData.assistedByWorkerId || null,
        discount: parseFloat(formData.discount) || 0,
        tax: parseFloat(formData.tax) || 0,
        paymentMethod: formData.paymentMethod,
        branchId: parseInt(selectedBranch || user?.branchId || 1),
        items: formData.items.filter(item => item.productName && parseFloat(item.quantity) > 0)
      };

      if (billData.items.length === 0) {
        alert('Please add at least one item with valid quantity to the bill');
        return;
      }

      await billingAPI.create(billData);
      alert('Bill created and stock updated successfully');
      setShowModal(false);
      fetchBills();
      fetchInventory();
    } catch (error) {
      console.error('Error creating bill:', error);
      const msg = error.response?.data?.message || error.message || 'Failed to create bill';
      alert('Error creating bill: ' + msg);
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

  if (loading) {
    return (
      <AppShell pageTitle="Billing & Registers">
        <div className="loading">Loading bills...</div>
      </AppShell>
    );
  }

  const dashboardPath = user?.role === 'OWNER' ? '/owner-dashboard' : '/admin-dashboard';

  return (
    <AppShell pageTitle="Billing & Registers">
      <div className="dashboard-header">
            <h2>Billing Management</h2>
            <div>
              <button onClick={() => navigate(dashboardPath)} className="btn btn-secondary">Back to Dashboard</button>
              <button onClick={handleCreate} className="btn btn-primary">+ Create Bill</button>
            </div>
          </div>

          <div className="filter-section">
            {user?.role === 'OWNER' && (
              <div className="filter-group">
                <label>Branch:</label>
                <select value={selectedBranch} onChange={handleBranchChange}>
                  <option value="">All Branches</option>
                  {branches.map(branch => (
                    <option key={branch.id} value={branch.id}>{branch.name}</option>
                  ))}
                </select>
              </div>
            )}
          </div>

          <div className="table-container">
            <table className="data-table">
              <thead>
                <tr>
                  <th>Bill #</th>
                  <th>Customer</th>
                  <th>Date & Time</th>
                  <th>Total Amount</th>
                  <th>Payment</th>
                  <th>Assisted By</th>
                  <th>Items Count</th>
                  <th>Actions</th>
                </tr>
              </thead>
              <tbody>
                {bills.map(bill => (
                  <tr key={bill.id}>
                    <td>
                      <span className="code-pill">{bill.billNumber || '#' + bill.id}</span>
                    </td>
                    <td>
                      <strong>{bill.customerName}</strong>
                      {bill.customerPhone && (
                        <div style={{ fontSize: '11px', color: 'var(--text-muted)' }}>{bill.customerPhone}</div>
                      )}
                    </td>
                    <td style={{ fontSize: '12px' }}>
                      {bill.createdAt ? new Date(bill.createdAt).toLocaleString() : '—'}
                    </td>
                    <td><strong>₹{Number(bill.totalAmount || 0).toFixed(2)}</strong></td>
                    <td>
                      <span className="badge badge-info">{bill.paymentMethod}</span>
                    </td>
                    <td>
                      {bill.assistedBy?.user?.name ? (
                        <span style={{ fontSize: '13px' }}>{bill.assistedBy.user.name}</span>
                      ) : (
                        <span style={{ color: 'var(--text-muted)', fontSize: '12px' }}>Self / Direct</span>
                      )}
                    </td>
                    <td>{bill.items?.length || 0} items</td>
                    <td>
                      <button onClick={() => handleDelete(bill.id)} className="btn btn-sm btn-danger">Delete</button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>

          {bills.length === 0 && (
            <div className="empty-state">
              <p>No bills found.</p>
            </div>
          )}

          {showModal && (
            <div className="modal">
              <div className="modal-content">
                <div className="modal-header">
                  <h3>Create New Bill</h3>
                  <button onClick={() => setShowModal(false)} className="close-button">&times;</button>
                </div>
                <form onSubmit={handleSubmit}>
                  <div className="form-row">
                    <div className="form-group">
                      <label>Customer Name *</label>
                      <input
                        type="text"
                        name="customerName"
                        value={formData.customerName}
                        onChange={handleInputChange}
                        placeholder="e.g. Walking Customer / Priya"
                        required
                      />
                    </div>
                    <div className="form-group">
                      <label>Customer Phone</label>
                      <input
                        type="text"
                        name="customerPhone"
                        value={formData.customerPhone}
                        onChange={handleInputChange}
                        placeholder="+91 XXXXX XXXXX"
                      />
                    </div>
                  </div>

                  <div className="form-row">
                    <div className="form-group">
                      <label>Payment Method *</label>
                      <select
                        name="paymentMethod"
                        value={formData.paymentMethod}
                        onChange={handleInputChange}
                        required
                      >
                        <option value="CASH">Cash</option>
                        <option value="CARD">Card</option>
                        <option value="UPI">UPI</option>
                        <option value="BANK_TRANSFER">Bank Transfer</option>
                      </select>
                    </div>
                    <div className="form-group">
                      <label>Assisted by Sales Staff (Optional)</label>
                      <select
                        name="assistedByWorkerId"
                        value={formData.assistedByWorkerId}
                        onChange={handleInputChange}
                      >
                        <option value="">None / Self Checkout</option>
                        {workers.map(w => (
                          <option key={w.id} value={w.id}>
                            {w.user?.name} ({w.designationLabel || w.designation || 'Staff'})
                          </option>
                        ))}
                      </select>
                    </div>
                  </div>

                  <div className="form-row">
                    <div className="form-group">
                      <label>Discount (₹)</label>
                      <input
                        type="number"
                        name="discount"
                        value={formData.discount}
                        onChange={handleInputChange}
                        step="0.01"
                        min="0"
                      />
                    </div>
                    <div className="form-group">
                      <label>Tax (₹)</label>
                      <input
                        type="number"
                        name="tax"
                        value={formData.tax}
                        onChange={handleInputChange}
                        step="0.01"
                        min="0"
                      />
                    </div>
                  </div>

                  <div className="bill-items-section">
                    <h4>Bill Items</h4>
                    {formData.items.map((item, index) => (
                      <div key={index} className="bill-item-row" style={{ display: 'grid', gridTemplateColumns: '2fr 1fr 1fr auto', gap: '10px', alignItems: 'end', marginBottom: '12px' }}>
                        <div className="form-group" style={{ margin: 0 }}>
                          <label>Product *</label>
                          <select
                            value={item.inventoryId || ''}
                            onChange={(e) => {
                              const invId = parseInt(e.target.value, 10);
                              const inv = inventory.find(i => i.id === invId);
                              if (inv) {
                                handleSelectInventoryItem(index, inv);
                              } else {
                                handleItemChange(index, 'inventoryId', '');
                                handleItemChange(index, 'productName', '');
                              }
                            }}
                            required
                          >
                            <option value="">-- Select Product from Inventory --</option>
                            {inventory.map(inv => (
                              <option key={inv.id} value={inv.id}>
                                {inv.name} (Stock: {inv.quantity} {inv.unit} | ₹{Number(inv.price || 0).toFixed(2)})
                              </option>
                            ))}
                          </select>
                        </div>
                        <div className="form-group" style={{ margin: 0 }}>
                          <label>Quantity</label>
                          <input
                            type="number"
                            value={item.quantity}
                            onChange={(e) => handleItemChange(index, 'quantity', e.target.value)}
                            step="0.01"
                            min="0.01"
                            required
                          />
                        </div>
                        <div className="form-group" style={{ margin: 0 }}>
                          <label>Unit Price (₹)</label>
                          <input
                            type="number"
                            value={item.price}
                            onChange={(e) => handleItemChange(index, 'price', e.target.value)}
                            step="0.01"
                            min="0"
                            required
                          />
                        </div>
                        <button
                          type="button"
                          onClick={() => handleRemoveItem(index)}
                          className="btn btn-sm btn-danger"
                          style={{ height: '38px' }}
                        >
                          Remove
                        </button>
                      </div>
                    ))}
                    <button type="button" onClick={handleAddItem} className="btn btn-secondary btn-sm">
                      + Add Item
                    </button>
                  </div>

                  <div className="bill-total">
                    <strong>Total: ₹{calculateTotal().toFixed(2)}</strong>
                  </div>

                  <div className="form-actions">
                    <button type="button" onClick={() => setShowModal(false)} className="btn btn-secondary">Cancel</button>
                    <button type="submit" className="btn btn-primary">Create Bill</button>
                  </div>
                </form>
              </div>
            </div>
          )}
    </AppShell>
  );
}

export default BillingManagement;
