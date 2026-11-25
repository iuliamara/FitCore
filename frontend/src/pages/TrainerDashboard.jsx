import React, { useState, useEffect } from 'react';
import axios from 'axios';

function TrainerDashboard({ onNavigate }) {
  const [stats, setStats] = useState({
    activeClients: 0,
    pendingRequests: 0,
    classesCreated: 0,
    upcomingClasses: 0,
    totalPlans: 0
  });
  const [pendingRequests, setPendingRequests] = useState([]);
  const [upcomingClasses, setUpcomingClasses] = useState([]);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    const trainerId = localStorage.getItem('userId');
    if (trainerId) {
      loadDashboardData(trainerId);
    } else {
      setLoading(false);
    }
  }, []);

  const loadDashboardData = async (trainerId) => {
    try {
      setLoading(true);

      // Load stats
      const statsResponse = await axios.get(`http://localhost:8081/api/trainer/${trainerId}/dashboard-stats`);
      setStats(statsResponse.data);

      // Load pending requests
      const pendingResponse = await axios.get(`http://localhost:8081/api/colaborari/trainer/${trainerId}/pending`);
      setPendingRequests(pendingResponse.data);

      // Load upcoming classes
      const classesResponse = await axios.get(`http://localhost:8081/api/trainer/${trainerId}/upcoming-classes`);
      setUpcomingClasses(classesResponse.data);

    } catch (error) {
      console.error('Error loading dashboard data:', error);
    } finally {
      setLoading(false);
    }
  };

  const handleAccept = async (colaborareId) => {
    try {
      await axios.put(`http://localhost:8081/api/colaborari/${colaborareId}/accept`);
      // Reload data after accepting
      const trainerId = localStorage.getItem('userId');
      loadDashboardData(trainerId);
    } catch (error) {
      console.error('Error accepting request:', error);
    }
  };

  const handleReject = async (colaborareId) => {
    try {
      await axios.put(`http://localhost:8081/api/colaborari/${colaborareId}/reject`);
      // Reload data after rejecting
      const trainerId = localStorage.getItem('userId');
      loadDashboardData(trainerId);
    } catch (error) {
      console.error('Error rejecting request:', error);
    }
  };

  if (loading) {
    return (
      <div className="app-layout">
        <div className="sidebar">
          <h1 className="logo">FitCore</h1>
          <nav>
            <button className="nav-item active">Tablou de bord</button>
            <button className="nav-item" onClick={() => onNavigate('trainer-clients')}>Clienții mei</button>
            <button className="nav-item" onClick={() => onNavigate('trainer-plans')}>Planuri antrenament</button>
            <button className="nav-item" onClick={() => onNavigate('trainer-classes')}>Gestionare clase</button>
          </nav>
          <button className="nav-logout" onClick={() => onNavigate('login')}>Deconectare</button>
        </div>
        <div className="main-content">
          <div className="loading">Se încarcă...</div>
        </div>
      </div>
    );
  }

  return (
    <div className="app-layout">

      {/* Sidebar */}
      <div className="sidebar">
        <h1 className="logo">FitCore</h1>
        <nav>
          <button className="nav-item active">Tablou de bord</button>
          <button className="nav-item" onClick={() => onNavigate('trainer-clients')}>Clienții mei</button>
          <button className="nav-item" onClick={() => onNavigate('trainer-plans')}>Planuri antrenament</button>
          <button className="nav-item" onClick={() => onNavigate('trainer-classes')}>Gestionare clase</button>
        </nav>
        <button className="nav-logout" onClick={() => onNavigate('login')}>Deconectare</button>
      </div>

      {/* Main content */}
      <div className="main-content">
        <div className="page-header">
          <h2>Bun venit, Ionuț!</h2>
          <p className="subtitle">Rezumatul activității tale ca antrenor.</p>
        </div>

        <div className="cards-grid">
          <div className="metric-card">
            <div className="metric-label">Clienți activi</div>
            <div className="metric-value">{stats.activeClients}</div>
          </div>
          <div className="metric-card">
            <div className="metric-label">Solicitări noi</div>
            <div className="metric-value">{stats.pendingRequests}</div>
            <div className="metric-sub green">necesită răspuns</div>
          </div>
          <div className="metric-card">
            <div className="metric-label">Clase create</div>
            <div className="metric-value">{stats.classesCreated}</div>
          </div>
          <div className="metric-card">
            <div className="metric-label">Clase viitoare</div>
            <div className="metric-value">{stats.upcomingClasses}</div>
          </div>
        </div>

        {/* Solicitari noi */}
        <div className="card">
          <div className="card-header">
            <h3>Solicitări noi</h3>
            <button className="btn-secondary" onClick={() => onNavigate('trainer-clients')}>
              Vezi toți clienții
            </button>
          </div>
          {pendingRequests.length === 0 ? (
            <p>Nu există solicitări noi.</p>
          ) : (
            pendingRequests.map(client => (
              <div className="trainer-row" key={client.id}>
                <div className="trainer-avatar">
                  {client.clientName.split(' ').map(n => n[0]).join('').toUpperCase()}
                </div>
                <div className="trainer-info">
                  <div className="trainer-name">{client.clientName}</div>
                  <div className="trainer-spec">Obiectiv: {client.clientGoal || 'Nespecificat'}</div>
                </div>
                <button
                  className="btn-primary"
                  style={{ padding: '6px 14px', fontSize: '13px', marginRight: '8px' }}
                  onClick={() => handleAccept(client.id)}
                >
                  Acceptă
                </button>
                <button
                  className="btn-danger-sm"
                  onClick={() => handleReject(client.id)}
                >
                  Refuză
                </button>
              </div>
            ))
          )}
        </div>

        {/* Clase viitoare */}
        <div className="card">
          <div className="card-header">
            <h3>Clase viitoare</h3>
            <button className="btn-secondary" onClick={() => onNavigate('trainer-classes')}>
              Vezi toate
            </button>
          </div>
          {upcomingClasses.length === 0 ? (
            <p>Nu există clase viitoare.</p>
          ) : (
            <table className="table">
              <thead>
                <tr>
                  <th>Clasă</th>
                  <th>Dată</th>
                  <th>Oră</th>
                  <th>Locuri</th>
                </tr>
              </thead>
              <tbody>
                {upcomingClasses.map(clasa => (
                  <tr key={clasa.id}>
                    <td><strong>{clasa.tip}</strong></td>
                    <td>{clasa.date}</td>
                    <td>{clasa.ora}</td>
                    <td>{clasa.locuri}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </div>

      </div>
    </div>
  );
}

export default TrainerDashboard