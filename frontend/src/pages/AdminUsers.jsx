function AdminUsers({ onNavigate }) {
  return (
    <div className="app-layout">

      {/* Sidebar */}
      <div className="sidebar">
        <h1 className="logo">FitCore</h1>
        <nav>
          <button className="nav-item" onClick={() => onNavigate('admin-dashboard')}>Tablou de bord</button>
          <button className="nav-item active">Utilizatori</button>
          <button className="nav-item" onClick={() => onNavigate('admin-subscriptions')}>Abonamente</button>
          <button className="nav-item" onClick={() => onNavigate('admin-notifications')}>Notificări</button>
          <button className="nav-item" onClick={() => onNavigate('admin-reports')}>Rapoarte</button>
        </nav>
        <button className="nav-logout" onClick={() => onNavigate('login')}>Deconectare</button>
      </div>

      <div className="main-content">
        <div className="page-header">
          <h2>Management utilizatori</h2>
          <p className="subtitle">Gestionează conturile clienților și antrenorilor.</p>
        </div>

        <div className="card">
          <div className="card-header">
            <h3>Toți utilizatorii</h3>
            <input type="text" placeholder="Caută utilizator..." style={{ width: '200px' }} />
          </div>
          <div className="sub-tabs-simple">
            <button className="sub-tab-btn active-tab">Clienți</button>
            <button className="sub-tab-btn">Antrenori</button>
          </div>
          <table className="table">
            <thead>
              <tr>
                <th>Nume</th>
                <th>Email</th>
                <th>Abonament</th>
                <th>Status</th>
                <th></th>
              </tr>
            </thead>
            <tbody>
              {[
                { initials: 'AM', name: 'Alexandru M.', email: 'alex.m@email.com', sub: 'VIP', active: true },
                { initials: 'LT', name: 'Laura T.', email: 'laura.t@email.com', sub: 'Full', active: true },
                { initials: 'GP', name: 'George P.', email: 'george.p@email.com', sub: 'Basic', active: true },
                { initials: 'IR', name: 'Ioana R.', email: 'ioana.r@email.com', sub: '—', active: false },
                { initials: 'MP', name: 'Mihai P.', email: 'mihai.p@email.com', sub: 'VIP', active: true },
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
                  <td>
                    <button className="btn-secondary" style={{ marginRight: '6px' }}>Editează</button>
                    <button className="btn-danger-sm">Suspendă</button>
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

export default AdminUsers