export const navigation = {
  CLIENT: [
    { path: '/member/dashboard', label: 'Tablou de bord' },
    { path: '/member/profile', label: 'Profilul meu' },
    { path: '/member/membership', label: 'Abonament' },
    { path: '/member/classes', label: 'Program clase' },
    { path: '/member/bookings', label: 'Rezervările mele' },
    { path: '/member/trainers', label: 'Antrenori' },
    { path: '/member/workout', label: 'Plan antrenament' },
  ],
  ANTRENOR: [
    { path: '/trainer/dashboard', label: 'Tablou de bord' },
    { path: '/trainer/clients', label: 'Clienții mei' },
    { path: '/trainer/plans', label: 'Planuri antrenament' },
    { path: '/trainer/classes', label: 'Gestionare clase' },
  ],
  ADMIN: [
    { path: '/admin/dashboard', label: 'Tablou de bord', demo: true },
    { path: '/admin/users', label: 'Utilizatori', demo: true },
    { path: '/admin/subscriptions', label: 'Abonamente' },
    { path: '/admin/notifications', label: 'Notificări', demo: true },
    { path: '/admin/reports', label: 'Rapoarte', demo: true },
  ],
}

export const roleNames = { CLIENT: 'Membru', ANTRENOR: 'Antrenor', ADMIN: 'Administrator' }
export const dashboardFor = role => navigation[role]?.[0].path ?? '/forbidden'
