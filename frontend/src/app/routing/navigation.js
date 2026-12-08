import {
  Bell, CalendarCheck, CalendarDays, ChartNoAxesColumnIncreasing, ClipboardList, CreditCard,
  Dumbbell, LayoutDashboard, UserRound, UsersRound,
} from 'lucide-react'

export const navigation = {
  CLIENT: [
    { path: '/member/dashboard', icon: LayoutDashboard, label: 'Tablou de bord' },
    { path: '/member/profile', icon: UserRound, label: 'Profilul meu' },
    { path: '/member/membership', icon: CreditCard, label: 'Abonament' },
    { path: '/member/classes', icon: CalendarDays, label: 'Program clase' },
    { path: '/member/bookings', icon: CalendarCheck, label: 'Rezervările mele' },
    { path: '/member/trainers', icon: UsersRound, label: 'Antrenori' },
    { path: '/member/workout', icon: Dumbbell, label: 'Plan antrenament' },
  ],
  ANTRENOR: [
    { path: '/trainer/dashboard', icon: LayoutDashboard, label: 'Tablou de bord' },
    { path: '/trainer/clients', icon: UsersRound, label: 'Clienții mei' },
    { path: '/trainer/plans', icon: ClipboardList, label: 'Planuri antrenament' },
    { path: '/trainer/classes', icon: CalendarDays, label: 'Gestionare clase' },
  ],
  ADMIN: [
    { path: '/admin/dashboard', icon: LayoutDashboard, label: 'Tablou de bord', demo: true },
    { path: '/admin/users', icon: UsersRound, label: 'Utilizatori', demo: true },
    { path: '/admin/subscriptions', icon: CreditCard, label: 'Abonamente' },
    { path: '/admin/notifications', icon: Bell, label: 'Notificări', demo: true },
    { path: '/admin/reports', icon: ChartNoAxesColumnIncreasing, label: 'Rapoarte', demo: true },
  ],
}

export const roleNames = { CLIENT: 'Membru', ANTRENOR: 'Antrenor', ADMIN: 'Administrator' }
export const dashboardFor = role => navigation[role]?.[0].path ?? '/forbidden'
