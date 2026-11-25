function AdminDashboard({ onNavigate }) {
  return (
    <div className="app-layout">

      {/* Sidebar */}
      <div className="sidebar">
        <h1 className="logo">FitCore</h1>
        <nav>
          <button className="nav-item active">Tablou de bord</button>
          <button className="nav-item" onClick={() => onNavigate('admin-users')}>Utilizatori</button>
          <button className="nav-item" onClick={() => onNavigate('admin-subscriptions')}>Abonamente</button>
          <button className="nav-item" onClick={() => onNavigate('admin-notifications')}>Notificări</button>
          <button className="nav-item" onClick={() => onNavigate('admin-reports')}>Rapoarte</button>
        </nav>
        <button className="nav-logout" onClick={() => onNavigate('login')}>Deconectare</button>
      </div>

      {/* Main content */}
      <div className="main-content">
        <div className="page-header">
          <h2>Panou administrativ</h2>
          <p className="subtitle">Rezumatul general al sălii.</p>
        </div>

        <div className="cards-grid" style={{ gridTemplateColumns: 'repeat(4, 1fr)' }}>
          <div className="metric-card">
            <div className="metric-label">Clienți activi</div>
            <div className="metric-value">142</div>
            <div className="metric-sub green">+8 luna aceasta</div>
          </div>
          <div className="metric-card">
            <div className="metric-label">Abonamente vândute</div>
            <div className="metric-value">38</div>
            <div className="metric-sub green">luna curentă</div>
          </div>
          <div className="metric-card">
            <div className="metric-label">Venit lunar</div>
            <div className="metric-value">7.240 RON</div>
          </div>
          <div className="metric-card">
            <div className="metric-label">Clase programate</div>
            <div className="metric-value">24</div>
            <div className="metric-sub green">săptămâna aceasta</div>
          </div>
        </div>

        {/* Vanzari pe tip abonament */}
        <div className="card">
          <div className="card-header">
            <h3>Vânzări pe tip abonament — Martie 2026</h3>
            <button className="btn-secondary" onClick={() => onNavigate('admin-reports')}>
              Vezi raport complet
            </button>
          </div>
          {[
            { label: 'VIP', value: 12, total: 38, color: '#7F77DD' },
            { label: 'Full', value: 18, total: 38, color: '#1D9E75' },
            { label: 'Basic', value: 8, total: 38, color: '#888780' },
          ].map(bar => (
            <div className="bar-row" key={bar.label}>
              <div className="bar-label">{bar.label}</div>
              <div className="bar-bg">
                <div
                  className="bar-fill"
                  style={{
                    width: `${Math.round(bar.value / bar.total * 100)}%`,
                    background: bar.color
                  }}
                >
                  <span className="bar-val">{bar.value}</span>
                </div>
              </div>
            </div>
          ))}
        </div>

        {/* Utilizatori recenti */}
        <div className="card">
          <div className="card-header">
            <h3>Utilizatori înregistrați recent</h3>
            <button className="btn-secondary" onClick={() => onNavigate('admin-users')}>
              Vezi toți
            </button>
          </div>
          <table className="table">
            <thead>
              <tr>
                <th>Nume</th>
                <th>Email</th>
                <th>Rol</th>
                <th>Abonament</th>
                <th>Status</th>
              </tr>
            </thead>
            <tbody>
              {[
                { initials: 'AM', name: 'Alexandru M.', email: 'alex.m@email.com', role: 'Client', sub: 'VIP', active: true },
                { initials: 'LT', name: 'Laura T.', email: 'laura.t@email.com', role: 'Client', sub: 'Full', active: true },
                { initials: 'IC', name: 'Ionuț C.', email: 'ionut.c@email.com', role: 'Antrenor', sub: '—', active: true },
                { initials: 'IR', name: 'Ioana R.', email: 'ioana.r@email.com', role: 'Client', sub: '—', active: false },
              ].map(u => (
                <tr key={u.name}>
                  <td>
                    <div style={{ display: 'flex', alignItems: 'center', gap: '8px' }}>
                      <div className="trainer-avatar" style={{ width: '30px', height: '30px', fontSize: '11px' }}>
                        {u.initials}
                      </div>
                      {u.name}
                    </div>
                  </td>
                  <td style={{ fontSize: '13px', color: '#888' }}>{u.email}</td>
                  <td style={{ fontSize: '13px' }}>{u.role}</td>
                  <td>
                    <span className={`badge ${u.sub === 'VIP' ? 'badge-vip' : u.sub === 'Full' ? 'badge-full' : 'badge-basic'}`}>
                      {u.sub}
                    </span>
                  </td>
                  <td>
                    <span className={`badge ${u.active ? 'badge-active' : 'badge-expired'}`}>
                      {u.active ? 'Activ' : 'Suspendat'}
                    </span>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>

      </div>
    </div>
  )
}

export default AdminDashboard