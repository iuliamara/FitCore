function Sidebar({ onNavigate, active, role }) {

  const clientNav = [
    { id: 'dashboard', label: 'Tablou de bord' },
    { id: 'profile', label: 'Profilul meu' },
    { id: 'subscription', label: 'Abonament' },
    { id: 'schedule', label: 'Program clase' },
    { id: 'bookings', label: 'Rezervările mele' },
    { id: 'trainers', label: 'Antrenori' },
    { id: 'workout', label: 'Plan antrenament' },
  ]

  const trainerNav = [
    { id: 'trainer-dashboard', label: 'Tablou de bord' },
    { id: 'trainer-clients', label: 'Clienții mei' },
    { id: 'trainer-plans', label: 'Planuri antrenament' },
    { id: 'trainer-classes', label: 'Gestionare clase' },
  ]

  const adminNav = [
    { id: 'admin-dashboard', label: 'Tablou de bord' },
    { id: 'admin-users', label: 'Utilizatori' },
    { id: 'admin-subscriptions', label: 'Abonamente' },
    { id: 'admin-notifications', label: 'Notificări' },
    { id: 'admin-reports', label: 'Rapoarte' },
  ]

  const normalizedRole = role?.toLowerCase()
  const navItems = normalizedRole === 'trainer' ? trainerNav : normalizedRole === 'admin' ? adminNav : clientNav

  return (
    <div className="sidebar">
      <h1 className="logo">FitCore</h1>
      <nav>
        {navItems.map(item => (
          <button
            key={item.id}
            className={`nav-item ${active === item.id ? 'active' : ''}`}
            onClick={() => onNavigate(item.id)}
          >
            {item.label}
          </button>
        ))}
      </nav>
      <button className="nav-logout" onClick={() => onNavigate('login')}>
        Deconectare
      </button>
    </div>
  )
}

export default Sidebar