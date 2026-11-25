function AdminNotifications({ onNavigate }) {
  return (
    <div className="app-layout">

      {/* Sidebar */}
      <div className="sidebar">
        <h1 className="logo">FitCore</h1>
        <nav>
          <button className="nav-item" onClick={() => onNavigate('admin-dashboard')}>Tablou de bord</button>
          <button className="nav-item" onClick={() => onNavigate('admin-users')}>Utilizatori</button>
          <button className="nav-item" onClick={() => onNavigate('admin-subscriptions')}>Abonamente</button>
          <button className="nav-item active">Notificări</button>
          <button className="nav-item" onClick={() => onNavigate('admin-reports')}>Rapoarte</button>
        </nav>
        <button className="nav-logout" onClick={() => onNavigate('login')}>Deconectare</button>
      </div>

      <div className="main-content">
        <div className="page-header">
          <h2>Configurare notificări</h2>
          <p className="subtitle">Setează alertele automate trimise clienților.</p>
        </div>

        <div className="card">
          <div className="card-header">
            <h3>Alerte expirare abonament</h3>
          </div>
          <div className="notif-row">
            <div>
              <div style={{ fontSize: '14px', fontWeight: '500' }}>Trimite notificare înainte de expirare</div>
              <div style={{ fontSize: '12px', color: '#888', marginTop: '2px' }}>Alertă automată pentru clienții cu abonament care expiră curând</div>
            </div>
            <div className="toggle toggle-on"></div>
          </div>
          <div className="form-grid" style={{ marginTop: '16px' }}>
            <div className="form-group">
              <label>Cu câte zile înainte</label>
              <input type="number" defaultValue="3" />
            </div>
          </div>
          <div className="form-group">
            <label>Mesaj notificare</label>
            <textarea
              defaultValue="Abonamentul tău expiră în {zile} zile. Reînnoiește-l acum pentru a continua accesul."
              style={{ width: '100%', height: '80px', padding: '10px', borderRadius: '8px', border: '1px solid #ddd', fontSize: '13px', resize: 'vertical' }}
            />
          </div>
          <button className="btn-primary" style={{ fontSize: '13px', padding: '7px 16px' }}>
            Salvează setările
          </button>
        </div>

        <div className="card">
          <div className="card-header">
            <h3>Alte notificări</h3>
          </div>
          {[
            { label: 'Confirmare rezervare clasă', on: true },
            { label: 'Anulare rezervare (cu 2h înainte)', on: true },
            { label: 'Solicitare antrenor acceptată', on: true },
            { label: 'Plan antrenament actualizat', on: false },
          ].map((n, i) => (
            <div className="notif-row" key={i}>
              <div style={{ fontSize: '14px' }}>{n.label}</div>
              <div className={`toggle ${n.on ? 'toggle-on' : 'toggle-off'}`}></div>
            </div>
          ))}
        </div>

      </div>
    </div>
  )
}

export default AdminNotifications