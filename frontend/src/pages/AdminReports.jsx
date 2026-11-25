function AdminReports({ onNavigate }) {
  return (
    <div className="app-layout">

      {/* Sidebar */}
      <div className="sidebar">
        <h1 className="logo">FitCore</h1>
        <nav>
          <button className="nav-item" onClick={() => onNavigate('admin-dashboard')}>Tablou de bord</button>
          <button className="nav-item" onClick={() => onNavigate('admin-users')}>Utilizatori</button>
          <button className="nav-item" onClick={() => onNavigate('admin-subscriptions')}>Abonamente</button>
          <button className="nav-item" onClick={() => onNavigate('admin-notifications')}>Notificări</button>
          <button className="nav-item active">Rapoarte</button>
        </nav>
        <button className="nav-logout" onClick={() => onNavigate('login')}>Deconectare</button>
      </div>

      <div className="main-content">
        <div className="page-header">
          <h2>Rapoarte financiare</h2>
          <p className="subtitle">Vizualizează veniturile din vânzări de abonamente.</p>
        </div>

        <div className="card">
          <div className="card-header">
            <h3>Generează raport</h3>
          </div>
          <div className="form-grid">
            <div className="form-group">
              <label>Data de început</label>
              <input type="date" defaultValue="2026-03-01" />
            </div>
            <div className="form-group">
              <label>Data de sfârșit</label>
              <input type="date" defaultValue="2026-03-31" />
            </div>
          </div>
          <button className="btn-primary" style={{ fontSize: '13px', padding: '7px 16px' }}>
            Generează raport
          </button>
        </div>

        <div className="card">
          <div className="card-header">
            <h3>Raport: Martie 2026</h3>
          </div>
          <div className="cards-grid" style={{ marginBottom: '20px' }}>
            <div className="metric-card">
              <div className="metric-label">Total venituri</div>
              <div className="metric-value">7.240 RON</div>
            </div>
            <div className="metric-card">
              <div className="metric-label">Abonamente vândute</div>
              <div className="metric-value">38</div>
            </div>
            <div className="metric-card">
              <div className="metric-label">Medie / abonament</div>
              <div className="metric-value">190 RON</div>
            </div>
          </div>

          <div style={{ fontSize: '13px', fontWeight: '500', color: '#888', marginBottom: '10px' }}>
            Defalcat pe tip
          </div>
          {[
            { label: 'VIP (12)', value: 3000, total: 7240, color: '#7F77DD' },
            { label: 'Full (18)', value: 3240, total: 7240, color: '#1D9E75' },
            { label: 'Basic (8)', value: 800, total: 7240, color: '#888780' },
          ].map(bar => (
            <div className="bar-row" key={bar.label}>
              <div className="bar-label" style={{ width: '70px' }}>{bar.label}</div>
              <div className="bar-bg">
                <div
                  className="bar-fill"
                  style={{
                    width: `${Math.round(bar.value / bar.total * 100)}%`,
                    background: bar.color
                  }}
                >
                  <span className="bar-val">{bar.value} RON</span>
                </div>
              </div>
            </div>
          ))}
        </div>

      </div>
    </div>
  )
}

export default AdminReports