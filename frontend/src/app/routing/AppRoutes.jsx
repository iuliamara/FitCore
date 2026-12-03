import { Navigate, Route, Routes } from 'react-router'
import { PublicOnly, RequireAuth, RequireRole, RootRedirect } from '../../auth/RouteGuards'
import PublicLayout from '../../components/layout/PublicLayout'
import AppShell from '../../components/layout/AppShell'
import Login from '../../pages/Login'
import SignUp from '../../pages/SignUp'
import Dashboard from '../../pages/Dashboard'
import Profile from '../../pages/Profile'
import Subscription from '../../pages/Subscription'
import Schedule from '../../pages/Schedule'
import Bookings from '../../pages/Bookings'
import Trainers from '../../pages/Trainers'
import Workout from '../../pages/Workout'
import TrainerDashboard from '../../pages/TrainerDashboard'
import TrainerClients from '../../pages/TrainerClients'
import TrainerPlans from '../../pages/TrainerPlans'
import TrainerClasses from '../../pages/TrainerClasses'
import AdminDashboard from '../../pages/AdminDashboard'
import AdminUsers from '../../pages/AdminUsers'
import AdminSubscriptions from '../../pages/AdminSubscriptions'
import AdminNotifications from '../../pages/AdminNotifications'
import AdminReports from '../../pages/AdminReports'
import Forbidden from '../../pages/Forbidden'
import NotFound from '../../pages/NotFound'
import CheckoutReturn from '../../billing/CheckoutReturn'

export default function AppRoutes() {
  return <Routes>
    <Route path="/" element={<RootRedirect />} />
    <Route element={<PublicOnly />}>
      <Route element={<PublicLayout />}>
        <Route path="login" element={<Login />} />
        <Route path="signup" element={<SignUp />} />
      </Route>
    </Route>
    <Route element={<RequireAuth />}>
      <Route path="forbidden" element={<Forbidden />} />
      <Route element={<AppShell />}>
        <Route element={<RequireRole role="CLIENT" />}>
          <Route path="member">
            <Route index element={<Navigate to="dashboard" replace />} />
            <Route path="dashboard" element={<Dashboard />} />
            <Route path="profile" element={<Profile />} />
            <Route path="membership" element={<Subscription />} />
            <Route path="checkout" element={<CheckoutReturn />} />
            <Route path="classes" element={<Schedule />} />
            <Route path="bookings" element={<Bookings />} />
            <Route path="trainers" element={<Trainers />} />
            <Route path="workout" element={<Workout />} />
          </Route>
        </Route>
        <Route element={<RequireRole role="ANTRENOR" />}>
          <Route path="trainer">
            <Route index element={<Navigate to="dashboard" replace />} />
            <Route path="dashboard" element={<TrainerDashboard />} />
            <Route path="clients" element={<TrainerClients />} />
            <Route path="plans" element={<TrainerPlans />} />
            <Route path="classes" element={<TrainerClasses />} />
          </Route>
        </Route>
        <Route element={<RequireRole role="ADMIN" />}>
          <Route path="admin">
            <Route index element={<Navigate to="dashboard" replace />} />
            <Route path="dashboard" element={<AdminDashboard />} />
            <Route path="users" element={<AdminUsers />} />
            <Route path="subscriptions" element={<AdminSubscriptions />} />
            <Route path="notifications" element={<AdminNotifications />} />
            <Route path="reports" element={<AdminReports />} />
          </Route>
        </Route>
      </Route>
    </Route>
    <Route path="*" element={<NotFound />} />
  </Routes>
}
