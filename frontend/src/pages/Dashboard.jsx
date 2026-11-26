import { getCurrentUser } from '../../api'
import { useState, useEffect } from 'react'
import Sidebar from '../components/Sidebar'
import { getRezervari, cancelRezervare } from '../../api'

const goalLabels = {
  tonifiere: 'Tonifiere musculară',
  slabire: 'Slăbire',
  masa: 'Creștere masă musculară',
  conditie: 'Îmbunătățire condiție fizică',
}

function Dashboard({ onNavigate }) {
  const [user, setUser] = useState(null)
  const [loading, setLoading] = useState(true)
  const [upcomingBookings, setUpcomingBookings] = useState([])

  const fetchUpcomingBookings = async (userId) => {
    try {
      const response = await getRezervari(userId)
      const bookings = response.data || []
      const today = new Date()
      today.setHours(0, 0, 0, 0)
      const upcoming = bookings.filter(b => b.clasa && new Date(b.clasa.dataOra) >= today)
      setUpcomingBookings(upcoming)
    } catch (error) {
      console.error('Eroare la încărcarea rezervărilor:', error)
      setUpcomingBookings([])
    }
    setLoading(false)
  }

  useEffect(() => {
    const storedUser = getCurrentUser()
    if (storedUser) {
      // eslint-disable-next-line react-hooks/set-state-in-effect -- Preserve mount-time hydration from the server-verified session cache and the existing initial render.
      setUser(storedUser)
      fetchUpcomingBookings(storedUser.id)
    } else {
      setLoading(false)
    }
  }, [])

  const handleCancel = async (bookingId) => {
    try {
      await cancelRezervare(bookingId)
      setUpcomingBookings(prev => prev.filter(b => b.id !== bookingId))
    } catch (error) {
      console.error('Eroare la anularea rezervării:', error)
    }
  }

  // Funcție de formatare a datei pentru interfață
  const MONTHS = ['Ian', 'Feb', 'Mar', 'Apr', 'Mai', 'Iun', 'Iul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec']
  const DAY_NAMES = ['Duminică', 'Luni', 'Marți', 'Miercuri', 'Joi', 'Vineri', 'Sâmbătă']

  const formatClassDate = (dateStr) => {
    if(!dateStr) return '—'
    const d = new Date(dateStr)
    return `${DAY_NAMES[d.getDay()]}, ${d.getDate()} ${MONTHS[d.getMonth()]}`
  }

  return (
    <div className="app-layout">
      {/* Sidebar configurat pentru rolul de CLIENT[cite: 9] */}
      <Sidebar onNavigate={onNavigate} active="dashboard" role="CLIENT" />

      <div className="main-content">
        {loading ? (
          <div className="empty-state">Se încarcă datele...</div>
        ) : (
          <>
            <div className="page-header">
              <h2>Bun venit, {user?.nume || 'utilizator'}!</h2>
              <p className="subtitle">Iată un rezumat al activității tale fitness.</p>
            </div>

            <div className="cards-grid">
              <div className="metric-card">
                <div className="metric-label">Rezervări viitoare</div>
                <div className="metric-value">{upcomingBookings.length}</div>
                <div className="metric-sub green">săptămâna aceasta</div>
              </div>
              <div className="metric-card">
                <div className="metric-label">Obiectiv curent</div>
                <div className="metric-value" style={{ fontSize: '16px', marginTop: '4px' }}>
                  {goalLabels[user?.obiectiv] || user?.obiectiv || 'Nesetat'}
                </div>
              </div>
              <div className="metric-card">
                <div className="metric-label">Greutate actuală</div>
                <div className="metric-value">
                  {user?.greutate > 0 ? `${user.greutate} kg` : 'Completă profilul'}
                </div>
              </div>
            </div>

            <div className="card">
              <div className="card-header">
                <h3>Rezervările tale recente</h3>
                <button className="btn-secondary" onClick={() => onNavigate('schedule')}>
                  Vezi tot programul
                </button>
              </div>

              {upcomingBookings.length === 0 ? (
                <div className="empty-state">
                  <p>Nu ai rezervări active momentan.</p>
                  <button className="btn-primary" onClick={() => onNavigate('schedule')}>
                    Rezervă o clasă
                  </button>
                </div>
              ) : (
                <table className="table">
                  <thead>
                    <tr>
                      <th>Clasă</th>
                      <th>Data</th>
                      <th>Oră</th>
                      <th>Acțiuni</th>
                    </tr>
                  </thead>
                  <tbody>
                    {upcomingBookings.map(b => (
                      <tr key={b.id}>
                        <td><strong>{b.clasa?.tip || 'Clasă'}</strong></td>
                        <td>{formatClassDate(b.clasa?.dataOra)}</td>
                        <td>{b.clasa?.dataOra ? new Date(b.clasa.dataOra).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' }) : '—'}</td>
                        <td>
                          <button className="btn-danger-sm" onClick={() => handleCancel(b.id)}>
                            Anulează
                          </button>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              )}
            </div>
          </>
        )}
      </div>
    </div>
  )
}

export default Dashboard
