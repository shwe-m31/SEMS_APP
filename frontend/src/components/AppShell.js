import React, { useState, useEffect } from 'react';
import { Link, useLocation, useNavigate } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';
import { useRealtime } from '../context/RealtimeContext';
import { useTheme } from '../context/ThemeContext';
import BrandLogo from './BrandLogo';
import './AppShell.css';

function NavIcon({ path }) {
  const props = {
    width: 18,
    height: 18,
    viewBox: '0 0 24 24',
    fill: 'none',
    stroke: 'currentColor',
    strokeWidth: 1.9,
    strokeLinecap: 'round',
    strokeLinejoin: 'round',
    'aria-hidden': 'true',
  };

  if (path.includes('dashboard')) {
    return (
      <svg {...props}>
        <rect x="3" y="3" width="7" height="9" rx="1.5" />
        <rect x="14" y="3" width="7" height="5" rx="1.5" />
        <rect x="14" y="12" width="7" height="9" rx="1.5" />
        <rect x="3" y="16" width="7" height="5" rx="1.5" />
      </svg>
    );
  }
  if (path === '/branches') {
    return (
      <svg {...props}>
        <path d="M3 21h18" />
        <path d="M5 21V7l7-4 7 4v14" />
        <path d="M9 21v-6h6v6" />
      </svg>
    );
  }
  if (path === '/admins' || path.includes('worker')) {
    return (
      <svg {...props}>
        <path d="M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2" />
        <circle cx="9" cy="7" r="4" />
        <path d="M22 21v-2a4 4 0 0 0-3-3.87" />
        <path d="M16 3.13a4 4 0 0 1 0 7.75" />
      </svg>
    );
  }
  if (path === '/tasks') {
    return (
      <svg {...props}>
        <path d="M9 11l3 3L22 4" />
        <path d="M21 12v7a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h11" />
      </svg>
    );
  }
  if (path === '/attendance') {
    return (
      <svg {...props}>
        <rect x="3" y="4" width="18" height="18" rx="2" />
        <path d="M16 2v4M8 2v4M3 10h18" />
        <path d="M9 16l2 2 4-4" />
      </svg>
    );
  }
  if (path === '/shifts') {
    return (
      <svg {...props}>
        <circle cx="12" cy="12" r="9" />
        <path d="M12 7v5l3 2" />
      </svg>
    );
  }
  if (path === '/inventory') {
    return (
      <svg {...props}>
        <path d="M21 16V8a2 2 0 0 0-1-1.73l-7-4a2 2 0 0 0-2 0l-7 4A2 2 0 0 0 3 8v8a2 2 0 0 0 1 1.73l7 4a2 2 0 0 0 2 0l7-4A2 2 0 0 0 21 16z" />
        <path d="M3.27 6.96L12 12.01l8.73-5.05M12 22.08V12" />
      </svg>
    );
  }
  if (path === '/billing') {
    return (
      <svg {...props}>
        <path d="M4 2v20l2-1 2 1 2-1 2 1 2-1 2 1 2-1 2 1V2l-2 1-2-1-2 1-2-1-2 1-2-1-2 1Z" />
        <path d="M8 7h8M8 11h8M8 15h5" />
      </svg>
    );
  }
  if (path === '/expenses') {
    return (
      <svg {...props}>
        <rect x="2" y="5" width="20" height="14" rx="2" />
        <path d="M2 10h20" />
      </svg>
    );
  }
  if (path === '/sales') {
    return (
      <svg {...props}>
        <path d="M3 3v18h18" />
        <path d="M18 9l-5 5-4-4-3 3" />
      </svg>
    );
  }
  if (path === '/logistics') {
    return (
      <svg {...props}>
        <rect x="1" y="3" width="15" height="13" rx="1" />
        <path d="M16 8h4l3 3v5h-7V8z" />
        <circle cx="5.5" cy="18.5" r="2.5" />
        <circle cx="18.5" cy="18.5" r="2.5" />
      </svg>
    );
  }
  if (path === '/ai-insights') {
    return (
      <svg {...props}>
        <path d="M12 2l2.4 7.2L22 12l-7.6 2.8L12 22l-2.4-7.2L2 12l7.6-2.8z" />
      </svg>
    );
  }
  if (path === '/reports') {
    return (
      <svg {...props}>
        <path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z" />
        <path d="M14 2v6h6M8 13h8M8 17h6" />
      </svg>
    );
  }
  if (path === '/notifications') {
    return (
      <svg {...props}>
        <path d="M18 8A6 6 0 0 0 6 8c0 7-3 9-3 9h18s-3-2-3-9" />
        <path d="M13.73 21a2 2 0 0 1-3.46 0" />
      </svg>
    );
  }
  return (
    <svg {...props}>
      <circle cx="12" cy="12" r="3" />
      <path d="M19.4 15a1.65 1.65 0 0 0 .33 1.82l.06.06a2 2 0 1 1-2.83 2.83l-.06-.06a1.65 1.65 0 0 0-1.82-.33 1.65 1.65 0 0 0-1 1.51V21a2 2 0 0 1-4 0v-.09A1.65 1.65 0 0 0 9 19.4a1.65 1.65 0 0 0-1.82.33l-.06.06a2 2 0 1 1-2.83-2.83l.06-.06a1.65 1.65 0 0 0 .33-1.82 1.65 1.65 0 0 0-1.51-1H3a2 2 0 0 1 0-4h.09A1.65 1.65 0 0 0 4.6 9a1.65 1.65 0 0 0-.33-1.82l-.06-.06a2 2 0 1 1 2.83-2.83l.06.06a1.65 1.65 0 0 0 1.82.33H9a1.65 1.65 0 0 0 1-1.51V3a2 2 0 0 1 4 0v.09a1.65 1.65 0 0 0 1 1.51 1.65 1.65 0 0 0 1.82-.33l.06-.06a2 2 0 1 1 2.83 2.83l-.06.06a1.65 1.65 0 0 0-.33 1.82V9c.26.6.77 1.02 1.4 1.11H21a2 2 0 0 1 0 4h-.09a1.65 1.65 0 0 0-1.51 1z" />
    </svg>
  );
}

export default function AppShell({ children, pageTitle }) {
  const { user, logout } = useAuth();
  const { unreadCount, connected, refreshUnread } = useRealtime();
  const { theme, toggleTheme } = useTheme();
  const location = useLocation();
  const navigate = useNavigate();
  const [mobileOpen, setMobileOpen] = useState(false);
  const [sidebarCollapsed, setSidebarCollapsed] = useState(() => {
    try {
      return localStorage.getItem('sems_sidebar_collapsed') === 'true';
    } catch {
      return false;
    }
  });

  const handleSidebarToggle = () => {
    if (window.innerWidth <= 900) {
      setMobileOpen(prev => !prev);
    } else {
      setSidebarCollapsed(prev => {
        const next = !prev;
        try {
          localStorage.setItem('sems_sidebar_collapsed', String(next));
        } catch {
          // ignore storage errors
        }
        return next;
      });
    }
  };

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
            className="sidebar-hamburger-btn"
            onClick={handleSidebarToggle}
            aria-label="Toggle navigation menu"
            aria-expanded={mobileOpen || !sidebarCollapsed}
            title="Toggle sidebar"
          >
            <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.1" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
              <line x1="3" y1="6" x2="21" y2="6" />
              <line x1="3" y1="12" x2="21" y2="12" />
              <line x1="3" y1="18" x2="21" y2="18" />
            </svg>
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
        <aside className={`app-sidebar ${sidebarCollapsed ? 'collapsed' : ''} ${mobileOpen ? 'mobile-open' : ''}`}>
          <ul className="sidebar-nav-list">
            {navLinks.map(item => {
              const isActive = currentPath === item.path;
              return (
                <li key={item.path}>
                  <Link
                    to={item.path}
                    className={`sidebar-link ${isActive ? 'active' : ''}`}
                    onClick={() => setMobileOpen(false)}
                    title={sidebarCollapsed ? item.label : undefined}
                  >
                    <span className="sidebar-link-icon">
                      <NavIcon path={item.path} />
                    </span>
                    <span className="sidebar-link-label">{item.label}</span>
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
