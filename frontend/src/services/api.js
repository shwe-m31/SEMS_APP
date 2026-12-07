import axios from 'axios';

const API_BASE_URL = process.env.REACT_APP_API_URL || 'http://localhost:8080/api';

const api = axios.create({
  baseURL: API_BASE_URL,
  headers: {
    'Content-Type': 'application/json',
  },
});

// Add token to requests
api.interceptors.request.use(
  (config) => {
    const token = localStorage.getItem('token');
    if (token) {
      config.headers.Authorization = `Bearer ${token}`;
    }
    return config;
  },
  (error) => {
    return Promise.reject(error);
  }
);

// Auth API
export const authAPI = {
  login: (credentials) => api.post('/auth/login', credentials),
  loginAdmin: (credentials) => api.post('/auth/login-admin', credentials),
  loginWorker: (credentials) => api.post('/auth/login-worker', credentials),
  register: (userData) => api.post('/auth/register', userData),
  registerOwner: (data) => api.post('/auth/register-owner', data),
  changePassword: (data) => api.post('/auth/change-password', data),
  getCurrentUser: () => api.get('/auth/me'),
};

// Dashboard API
export const dashboardAPI = {
  getOwnerDashboard: (params) => api.get('/dashboard/owner', { params }),
  getAdminDashboard: () => api.get('/dashboard/admin'),
  getWorkerDashboard: () => api.get('/dashboard/worker'),
};

// Branch API
export const branchAPI = {
  getAll: () => api.get('/branches'),
  getById: (id) => api.get(`/branches/${id}`),
  create: (branch) => api.post('/branches', branch),
  update: (id, branch) => api.put(`/branches/${id}`, branch),
  delete: (id) => api.delete(`/branches/${id}`),
};

// Worker API
export const workerAPI = {
  getByBranch: (branchId) => api.get(`/workers/branch/${branchId}`),
  getById: (id) => api.get(`/workers/${id}`),
  create: (workerData) => api.post('/workers', workerData),
  update: (id, worker) => api.put(`/workers/${id}`, worker),
  delete: (id) => api.delete(`/workers/${id}`),
  resetPassword: (id) => api.post(`/workers/${id}/reset-password`),
};

// Admin API
export const adminAPI = {
  getAll: () => api.get('/admins'),
  getById: (id) => api.get(`/admins/${id}`),
  create: (adminData) => api.post('/admins', adminData),
  update: (id, admin) => api.put(`/admins/${id}`, admin),
  delete: (id) => api.delete(`/admins/${id}`),
  resetPassword: (id) => api.post(`/admins/${id}/reset-password`),
};

// Task API
export const taskAPI = {
  getAll: () => api.get('/tasks'),
  getByBranch: (branchId) => api.get(`/tasks/branch/${branchId}`),
  getByWorker: (workerId) => api.get(`/tasks/worker/${workerId}`),
  getById: (id) => api.get(`/tasks/${id}`),
  getHistory: (id) => api.get(`/tasks/${id}/history`),
  create: (taskData) => api.post('/tasks', taskData),
  update: (id, task) => api.put(`/tasks/${id}`, task),
  accept: (id) => api.post(`/tasks/${id}/accept`),
  updateProgress: (id, data) => api.post(`/tasks/${id}/progress`, data),
  complete: (id, data) => api.post(`/tasks/${id}/complete`, data),
  reassign: (id, workerId) => api.put(`/tasks/${id}/assign`, { workerId }),
  delete: (id) => api.delete(`/tasks/${id}`),
};

// Attendance API
export const attendanceAPI = {
  getByWorker: (workerId) => api.get(`/attendance/worker/${workerId}`),
  getByBranchAndDate: (branchId, date) => api.get(`/attendance/branch/${branchId}/${date}`),
  getByBranchRange: (branchId, from, to) =>
    api.get(`/attendance/branch/${branchId}/range`, { params: { from, to } }),
  mark: (attendanceData) => api.post('/attendance', attendanceData),
  checkIn: () => api.post('/attendance/check-in'),
  checkOut: () => api.post('/attendance/check-out'),
  update: (id, attendanceData) => api.put(`/attendance/${id}`, attendanceData),
};

// Shift API
export const shiftAPI = {
  getByBranch: (branchId) => api.get(`/shifts/branch/${branchId}`),
  getById: (id) => api.get(`/shifts/${id}`),
  create: (shiftData) => api.post('/shifts', shiftData),
  update: (id, shift) => api.put(`/shifts/${id}`, shift),
  delete: (id) => api.delete(`/shifts/${id}`),
};

// Inventory API
export const inventoryAPI = {
  getAll: () => api.get('/inventory'),
  getByBranch: (branchId) => branchId ? api.get(`/inventory/branch/${branchId}`) : api.get('/inventory'),
  getLowStock: (branchId) => branchId ? api.get(`/inventory/low-stock/${branchId}`) : api.get('/inventory/low-stock'),
  getById: (id) => api.get(`/inventory/${id}`),
  create: (inventoryData) => api.post('/inventory', inventoryData),
  update: (id, inventory) => api.put(`/inventory/${id}`, inventory),
  updateStock: (id, stockData) => api.patch(`/inventory/${id}/stock`, stockData),
  getTransactions: (branchId) => branchId ? api.get(`/inventory/transactions/branch/${branchId}`) : api.get('/inventory/transactions'),
  delete: (id) => api.delete(`/inventory/${id}`),
};

// Billing API
export const billingAPI = {
  getAll: () => api.get('/billing'),
  getByBranch: (branchId) => branchId ? api.get(`/billing/branch/${branchId}`) : api.get('/billing'),
  getById: (id) => api.get(`/billing/${id}`),
  create: (billData) => api.post('/billing', billData),
  delete: (id) => api.delete(`/billing/${id}`),
};

// Expense API
export const expenseAPI = {
  getAll: () => api.get('/expenses'),
  getByBranch: (branchId) => branchId ? api.get(`/expenses/branch/${branchId}`) : api.get('/expenses'),
  getById: (id) => api.get(`/expenses/${id}`),
  create: (expenseData) => api.post('/expenses', expenseData),
  update: (id, expense) => api.put(`/expenses/${id}`, expense),
  delete: (id) => api.delete(`/expenses/${id}`),
};

// Logistics API
export const logisticsAPI = {
  getByBranch: (branchId) => api.get(`/logistics/branch/${branchId}`),
  getById: (id) => api.get(`/logistics/${id}`),
  create: (logisticsData) => api.post('/logistics', logisticsData),
  update: (id, logistics) => api.put(`/logistics/${id}`, logistics),
  dispatch: (id) => api.post(`/logistics/${id}/dispatch`),
  receive: (id) => api.post(`/logistics/${id}/receive`),
  delete: (id) => api.delete(`/logistics/${id}`),
};

// Sales API
export const salesAPI = {
  getAll: (startDate, endDate) => api.get('/sales', { params: { startDate, endDate } }),
  getByBranch: (branchId) => branchId ? api.get(`/sales/branch/${branchId}`) : api.get('/sales'),
  getByBranchAndDateRange: (branchId, startDate, endDate) =>
    branchId
      ? api.get(`/sales/branch/${branchId}/range`, { params: { startDate, endDate } })
      : api.get('/sales', { params: { startDate, endDate } }),
  getTotalByBranch: (branchId, startDate, endDate) =>
    branchId
      ? api.get(`/sales/total/branch/${branchId}`, { params: { startDate, endDate } })
      : api.get('/sales/total', { params: { startDate, endDate } }),
};

// AI Analytics API
export const aiAPI = {
  forecastInventory: (branchId, itemName) => api.get(`/ai/forecast/inventory/${branchId}/${itemName}`),
  predictSales: (branchId) => api.get(`/ai/predict/sales/${branchId}`),
  analyzeProductivity: (branchId) => api.get(`/ai/analyze/productivity/${branchId}`),
  detectAnomalies: (branchId) => api.get(`/ai/detect/anomalies/${branchId}`),
  getPredictions: (branchId) => api.get(`/ai/predictions/${branchId}`),
  getAnomalies: (branchId) => api.get(`/ai/anomalies/${branchId}`),
  updateAnomalyStatus: (id, status) => api.put(`/ai/anomalies/${id}/status`, { status }),
  getInsights: (params) => api.get('/ai/insights', { params }),
  getMlSalesForecast: (params) => api.get('/ai/ml/sales-forecast', { params }),
  getMlModelStatus: (params) => api.get('/ai/ml/model-status', { params }),
  getMlModelMetrics: (params) => api.get('/ai/ml/model-metrics', { params }),
  trainMlSalesModel: (branchId) => api.post('/ai/ml/train', null, { params: branchId ? { branchId } : {} }),
};

// Business reports API
export const reportsAPI = {
  catalog: () => api.get('/reports/catalog'),
  get: (params) => api.get('/reports', { params }),
  exportCsv: (params) => api.get('/reports/export', { params, responseType: 'blob' }),
};

// Notification API
export const notificationAPI = {
  getAll: () => api.get('/notifications'),
  getUnreadCount: () => api.get('/notifications/count'),
  markAsRead: (id) => api.put(`/notifications/${id}/read`),
  markAllAsRead: () => api.put('/notifications/read-all'),
};

// Worker Shift API
export const workerShiftAPI = {
  getAll: () => api.get('/worker-shifts'),
  create: (assignmentData) => api.post('/worker-shifts', assignmentData),
  delete: (id) => api.delete(`/worker-shifts/${id}`),
};

// Restaurant Order & Operations API
export const restaurantAPI = {
  getOrders: () => api.get('/restaurant/orders'),
  getMenu: () => api.get('/restaurant/menu'),
  createOrder: (orderData) => api.post('/restaurant/orders', orderData),
  acceptOrder: (id) => api.post(`/restaurant/orders/${id}/accept`),
  startOrder: (id) => api.post(`/restaurant/orders/${id}/start`),
  readyOrder: (id) => api.post(`/restaurant/orders/${id}/ready`),
  serveOrder: (id) => api.post(`/restaurant/orders/${id}/serve`),
  payOrder: (id, paymentData) => api.post(`/restaurant/orders/${id}/pay`, paymentData),
  reportIssue: (issueData) => api.post('/restaurant/issues', issueData),
  getIssues: () => api.get('/restaurant/issues'),
};

export default api;
