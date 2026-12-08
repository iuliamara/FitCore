import { Link, NavLink, useNavigate } from 'react-router'
import { LogOut, X } from 'lucide-react'
import { useAuth } from '../auth/useAuth'
import { dashboardFor, navigation, roleNames } from '../app/routing/navigation'
import Brand from './layout/Brand'

export default function Sidebar({ collapsed = false, onClose }) {
  const { account, role, logout, pending } = useAuth()
  const navigate = useNavigate()
  const loggingOut = pending === 'logout'
  const logoutLabel = loggingOut ? 'Se deconectează…' : 'Deconectare'
  const initials = account.nume?.trim().split(/\s+/).slice(0, 2).map(name => name[0]).join('').toLocaleUpperCase('ro') || 'FC'
  const handleLogout = async () => {
    try { await logout(); navigate('/login', { replace: true }) }
    catch { /* AuthProvider retains the account and presents the network error. */ }
  }
  const handleLink = event => {
    if (event.button === 0 && !event.metaKey && !event.ctrlKey && !event.shiftKey && !event.altKey) onClose?.()
  }

  return <aside className="sidebar" id="app-sidebar">
    <div className="sidebar-header">
      <Link className="app-brand" to={dashboardFor(role)} aria-label="FitCore" onClick={handleLink}><Brand /></Link>
      {onClose && <button className="icon-button" type="button" aria-label="Închide navigarea" onClick={onClose} autoFocus>
        <X size={20} aria-hidden="true" />
      </button>}
    </div>
    <nav aria-label="Navigare principală">
      {navigation[role].map(({ path, label, icon }) => {
        const Icon = icon
        return <NavLink key={path} to={path} end aria-label={label} title={collapsed ? label : undefined}
          onClick={handleLink} className="nav-item">
          <Icon size={19} aria-hidden="true" />
          <span className="sidebar-label">{label}</span>
        </NavLink>
      })}
    </nav>
    <div className="sidebar-footer">
      <div className="sidebar-account" aria-label="Contul curent" title={collapsed ? account.nume : undefined}>
        <span className="sidebar-avatar" aria-hidden="true">{initials}</span>
        <span className="sidebar-label"><strong>{account.nume}</strong><small>{roleNames[role]}</small></span>
      </div>
      <button type="button" className="nav-item nav-logout" aria-label={logoutLabel} title={collapsed ? logoutLabel : undefined}
        disabled={loggingOut} onClick={handleLogout}>
        <LogOut size={19} aria-hidden="true" />
        <span className="sidebar-label">{logoutLabel}</span>
      </button>
    </div>
  </aside>
}
