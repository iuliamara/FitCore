import { Link, NavLink, useNavigate } from 'react-router'
import { useAuth } from '../auth/useAuth'
import { dashboardFor, navigation, roleNames } from '../app/routing/navigation'

export default function Sidebar() {
  const { account, role, logout, pending } = useAuth()
  const navigate = useNavigate()
  const handleLogout = async () => {
    try { await logout(); navigate('/login', { replace: true }) }
    catch { /* AuthProvider retains the account and presents the network error. */ }
  }
  return <aside className="sidebar">
    <h1 className="logo"><Link to={dashboardFor(role)}>FitCore</Link></h1>
    <div className="sidebar-account" aria-label="Contul curent">
      <strong>{account.nume}</strong><small>{roleNames[role]}</small>
    </div>
    <nav aria-label="Navigare principală">
      {navigation[role].map(item => <NavLink key={item.path} to={item.path} end
        className={({ isActive }) => `nav-item${isActive ? ' active' : ''}`}>{item.label}</NavLink>)}
    </nav>
    <button type="button" className="nav-logout" disabled={pending === 'logout'} onClick={handleLogout}>
      {pending === 'logout' ? 'Se deconectează...' : 'Deconectare'}
    </button>
  </aside>
}
