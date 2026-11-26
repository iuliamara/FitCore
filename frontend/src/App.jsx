import { useEffect, useState } from 'react'
import { getCurrentUser, logout, restoreSession, subscribeToSession } from '../api'
import Login from './pages/Login'
import SignUp from './pages/SignUp'
import Dashboard from './pages/Dashboard'
import Subscription from './pages/Subscription'
import Schedule from './pages/Schedule'
import Profile from './pages/Profile'
import Bookings from './pages/Bookings'
import Trainers from './pages/Trainers'
import Workout from './pages/Workout'
import TrainerDashboard from './pages/TrainerDashboard'
import TrainerClients from './pages/TrainerClients'
import TrainerPlans from './pages/TrainerPlans'
import TrainerClasses from './pages/TrainerClasses'
import AdminDashboard from './pages/AdminDashboard'
import AdminUsers from './pages/AdminUsers'
import AdminSubscriptions from './pages/AdminSubscriptions'
import AdminNotifications from './pages/AdminNotifications'
import AdminReports from './pages/AdminReports'

function App() {
  const [page, setPage] = useState('login')
  const [account, setAccount] = useState(null)
  const [ready, setReady] = useState(false)
  const [error, setError] = useState('')

  const home = user => user?.rol === 'ADMIN' ? 'admin-dashboard'
    : user?.rol === 'ANTRENOR' ? 'trainer-dashboard' : 'dashboard'

  useEffect(() => {
    let mounted = true
    const unsubscribe = subscribeToSession(user => {
      if (mounted) { setAccount(user); if (!user) setPage('login') }
    })
    const denied = () => setError('Nu ai permisiunea necesară pentru această acțiune.')
    window.addEventListener('fitcore-permission-denied', denied)
    restoreSession().then(user => { if (mounted && user) setPage(home(user)) })
      .catch(() => { if (mounted) setError('Serverul nu este disponibil. Reîncearcă autentificarea.') })
      .finally(() => { if (mounted) setReady(true) })
    return () => { mounted = false; unsubscribe(); window.removeEventListener('fitcore-permission-denied', denied) }
  }, [])

  const navigate = async target => {
    setError('')
    if (target === 'login' && getCurrentUser()) {
      try { await logout(); setPage('login') }
      catch { setError('Deconectarea nu a reușit. Reîncearcă.') }
      return
    }
    setPage(target)
  }
  if (!ready) return <div className="empty-state">Se verifică sesiunea...</div>
  const rolePages = {
    CLIENT: ['dashboard', 'subscription', 'schedule', 'profile', 'bookings', 'trainers', 'workout'],
    ANTRENOR: ['trainer-dashboard', 'trainer-clients', 'trainer-plans', 'trainer-classes'],
    ADMIN: ['admin-dashboard', 'admin-users', 'admin-subscriptions', 'admin-notifications', 'admin-reports'],
  }
  const active = account ? (rolePages[account.rol]?.includes(page) ? page : home(account))
    : page === 'signup' ? 'signup' : 'login'

  return (
    <>
      {error && <div role="alert" className="error-message">{error}</div>}
      {active === 'login' && <Login onNavigate={navigate} />}
      {active === 'signup' && <SignUp onNavigate={navigate} />}
      {active === 'dashboard' && <Dashboard onNavigate={navigate} />}
      {active === 'subscription' && <Subscription onNavigate={navigate} />}
      {active === 'schedule' && <Schedule onNavigate={navigate} />}
      {active === 'profile' && <Profile onNavigate={navigate} />}
      {active === 'bookings' && <Bookings onNavigate={navigate} />}
      {active === 'trainers' && <Trainers onNavigate={navigate} />}
      {active === 'workout' && <Workout onNavigate={navigate} />}
      {active === 'trainer-dashboard' && <TrainerDashboard onNavigate={navigate} />}
      {active === 'trainer-clients' && <TrainerClients onNavigate={navigate} />}
      {active === 'trainer-plans' && <TrainerPlans onNavigate={navigate} />}
      {active === 'trainer-classes' && <TrainerClasses onNavigate={navigate} />}
      {active === 'admin-dashboard' && <AdminDashboard onNavigate={navigate} />}
      {active === 'admin-users' && <AdminUsers onNavigate={navigate} />}
      {active === 'admin-subscriptions' && <AdminSubscriptions onNavigate={navigate} />}
      {active === 'admin-notifications' && <AdminNotifications onNavigate={navigate} />}
      {active === 'admin-reports' && <AdminReports onNavigate={navigate} />}
    </>
  )
}

export default App
