import { useState } from 'react'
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

  return (
    <>
      {page === 'login' && <Login onNavigate={setPage} />}
      {page === 'signup' && <SignUp onNavigate={setPage} />}
      {page === 'dashboard' && <Dashboard onNavigate={setPage} />}
      {page === 'subscription' && <Subscription onNavigate={setPage} />}
      {page === 'schedule' && <Schedule onNavigate={setPage} />}
      {page === 'profile' && <Profile onNavigate={setPage} />}
      {page === 'bookings' && <Bookings onNavigate={setPage} />}
      {page === 'trainers' && <Trainers onNavigate={setPage} />}
      {page === 'workout' && <Workout onNavigate={setPage} />}
      {page === 'trainer-dashboard' && <TrainerDashboard onNavigate={setPage} />}
      {page === 'trainer-clients' && <TrainerClients onNavigate={setPage} />}
      {page === 'trainer-plans' && <TrainerPlans onNavigate={setPage} />}
      {page === 'trainer-classes' && <TrainerClasses onNavigate={setPage} />}
      {page === 'admin-dashboard' && <AdminDashboard onNavigate={setPage} />}
      {page === 'admin-users' && <AdminUsers onNavigate={setPage} />}
      {page === 'admin-subscriptions' && <AdminSubscriptions onNavigate={setPage} />}
      {page === 'admin-notifications' && <AdminNotifications onNavigate={setPage} />}
      {page === 'admin-reports' && <AdminReports onNavigate={setPage} />}
    </>
  )
}

export default App