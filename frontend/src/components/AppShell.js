import React, { useState, useEffect } from 'react';
import { Link, useLocation, useNavigate } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';
import { useRealtime } from '../context/RealtimeContext';
import { useTheme } from '../context/ThemeContext';
import BrandLogo from './BrandLogo';
import './AppShell.css';

export default function AppShell({ children, pageTitle }) {
  const { user, logout } = useAuth();
  const { unreadCount, connected, refreshUnread } = useRealtime();
  const { theme, toggleTheme } = useTheme();
  const location = useLocation();
  const navigate = useNavigate();
  const [mobileOpen, setMobileOpen] = useState(false);

  useEffect(() => {
    document.title = pageTitle
      ? `${pageTitle} — YourHub 360`
      : 'YourHub 360 — An Enterprise Platform';
  }, [pageTitle]);

  const handleLogout = () => {
    logout();
    navigate('/login');
  };

  const role = user?.role || 'OWNER';

  const roleDashboardMap = {
    OWNER: '/owner-dashboard',
    ADMIN: '/admin-dashboard',
    WORKER: '/worker-dashboard'
  };

  const navItemsByRole = {
    OWNER: [
      { label: 'Dashboard', path: '/owner-dashboard' },
      { label: 'Branches', path: '/branches' },
      { label: 'Admins', path: '/admins' },
      { label: 'Workers', path: '/owner-workers' },
      { label: 'Tasks', path: '/tasks' },
      { label: 'Attendance', path: '/attendance' },
      { label: 'Inventory', path: '/inventory' },
      { label: 'Billing', path: '/billing' },
      { label: 'Expenses', path: '/expenses' },
      { label: 'Sales', path: '/sales' },
      { label: 'Logistics', path: '/logistics' },
      { label: 'AI Insights', path: '/ai-insights' },
      { label: 'Reports', path: '/reports' },
      { label: 'Settings', path: '/settings' }
    ],
    ADMIN: [
      { label: 'Dashboard', path: '/admin-dashboard' },
      { label: 'Workers', path: '/workers' },
      { label: 'Tasks', path: '/tasks' },
      { label: 'Attendance', path: '/attendance' },
      { label: 'Shifts', path: '/shifts' },
      { label: 'Inventory', path: '/inventory' },
      { label: 'Billing', path: '/billing' },
      { label: 'Expenses', path: '/expenses' },
      { label: 'Logistics', path: '/logistics' },
      { label: 'Sales', path: '/sales' },
      { label: 'AI Insights', path: '/ai-insights' },
      { label: 'Reports', path: '/reports' },
      { label: 'Settings', path: '/settings' }
    ],
    WORKER: [
      { label: 'Dashboard', path: '/worker-dashboard' },
      { label: 'Tasks', path: '/tasks' },
      { label: 'Attendance', path: '/attendance' },
      { label: 'Shifts', path: '/shifts' },
      { label: 'Inventory', path: '/inventory' },
      { label: 'Logistics', path: '/logistics' },
      { label: 'Notifications', path: '/notifications' },
      { label: 'Settings', path: '/settings' }
    ]
  };

  const navLinks = navItemsByRole[role] || navItemsByRole.OWNER;
  const currentPath = location.pathname;

  return (
    <div className="app-shell">
      {/* Header */}
      <header className="app-header">
        <div className="header-brand-wrap">
          <button
            type="button"
            className="mobile-menu-toggle"
            onClick={() => setMobileOpen(!mobileOpen)}
            aria-label="Toggle navigation menu"
          >
            {mobileOpen ? 'Close' : 'Menu'}
          </button>

          <Link to={roleDashboardMap[role] || '/'} className="brand-wordmark" aria-label="YourHub 360 Home">
            <BrandLogo size="sm" />
          </Link>

          <span className="header-divider" />
          <span className="header-context-title">
            {pageTitle || (role.charAt(0) + role.slice(1).toLowerCase() + ' Console')}
          </span>
        </div>

        <div className="header-actions">
          <button
            type="button"
            className="theme-toggle-btn"
            onClick={toggleTheme}
            aria-label="Toggle display theme"
          >
            {theme === 'dark' ? 'Light' : 'Dark'}
          </button>

          <Link
            to="/notifications"
            className="theme-toggle-btn"
            onClick={refreshUnread}
            title={connected ? 'Live updates connected' : 'Live updates unavailable - using polling'}
            style={{ position: 'relative', textDecoration: 'none' }}
          >
            Alerts
            {unreadCount > 0 && (
              <span
                aria-label={`${unreadCount} unread notifications`}
                style={{
                  marginLeft: 6,
                  background: 'var(--danger, #DC2626)',
                  color: '#fff',
                  borderRadius: 999,
                  padding: '1px 6px',
                  fontSize: 10,
                  fontWeight: 700,
                }}
              >
                {unreadCount > 99 ? '99+' : unreadCount}
              </span>
            )}
          </Link>

          <div className="header-user-badge">
            <span className="user-name-text">{user?.name || user?.username || 'User'}</span>
            <span className="role-pill-badge">{role}</span>
            <span
              title={connected ? 'Realtime connected' : 'Realtime offline - polling every 45s'}
              style={{
                display: 'inline-block',
                width: 7,
                height: 7,
                borderRadius: '50%',
                marginLeft: 6,
                background: connected ? '#16A34A' : '#9CA3AF',
              }}
            />
          </div>

          <button
            type="button"
            onClick={handleLogout}
            className="btn btn-secondary btn-sm"
          >
            Sign Out
          </button>
        </div>
      </header>

      {/* Main Body */}
      <div className="app-body">
        {/* Mobile backdrop */}
        <div
          className={`mobile-backdrop ${mobileOpen ? 'mobile-open' : ''}`}
          onClick={() => setMobileOpen(false)}
        />

        {/* Sidebar */}
        <aside className={`app-sidebar ${mobileOpen ? 'mobile-open' : ''}`}>
          <ul className="sidebar-nav-list">
            {navLinks.map(item => {
              const isActive = currentPath === item.path;
              return (
                <li key={item.path}>
                  <Link
                    to={item.path}
                    className={`sidebar-link ${isActive ? 'active' : ''}`}
                    onClick={() => setMobileOpen(false)}
                  >
                    <span>{item.label}</span>
                  </Link>
                </li>
              );
            })}
          </ul>

          <div className="sidebar-footer">
            <div className="org-summary-box">
              <div className="org-summary-name">
                {user?.organizationName || user?.branchName || 'YourHub 360 Enterprise'}
              </div>
              <div className="org-summary-meta">
                {role === 'OWNER' && 'Headquarters Unit'}
                {role === 'ADMIN' && (user?.branchCode ? `Branch ${user.branchCode}` : 'Branch Office')}
                {role === 'WORKER' && (user?.employeeId ? `ID: ${user.employeeId}` : 'Field Specialist')}
              </div>
            </div>
          </div>
        </aside>

        {/* Main Content Area */}
        <main className="app-main-content">
          {children}
        </main>
      </div>
    </div>
  );
}
