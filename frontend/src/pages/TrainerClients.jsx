import { useState, useEffect } from 'react'
import Sidebar from '../components/Sidebar'
import { getPendingRequests, getActiveClients, acceptRequest, rejectRequest } from '../../api'

function TrainerClients({ onNavigate }) {
  const [pendingRequests, setPendingRequests] = useState([])
  const [activeClients, setActiveClients] = useState([])
  const [loading, setLoading] = useState(true)

  const fetchData = async () => {
    const storedUser = JSON.parse(localStorage.getItem('user'))
    if (!storedUser) return

    try {
      const pendingRes = await getPendingRequests(storedUser.id)
      setPendingRequests(pendingRes.data || [])

      const activeRes = await getActiveClients(storedUser.id)
      setActiveClients(activeRes.data || [])
    } catch (error) {
      console.error('Eroare la încărcarea clienților:', error)
    }
    setLoading(false)
  }

  useEffect(() => {
    // eslint-disable-next-line react-hooks/set-state-in-effect -- This mount loader updates state after HTTP awaits; preserve its request timing.
    fetchData()
  }, [])

  const handleAccept = async (colaborareId) => {
    try {
      await acceptRequest(colaborareId)
      setPendingRequests(prev => prev.filter(r => r.id !== colaborareId))
      // Refetch active clients
      const storedUser = JSON.parse(localStorage.getItem('user'))
      const activeRes = await getActiveClients(storedUser.id)
      setActiveClients(activeRes.data || [])
    } catch (error) {
      console.error('Eroare la acceptarea cererii:', error)
    }
  }

  const handleReject = async (colaborareId) => {
    try {
      await rejectRequest(colaborareId)
      setPendingRequests(prev => prev.filter(r => r.id !== colaborareId))
    } catch (error) {
      console.error('Eroare la refuzarea cererii:', error)
    }
  }

  const getInitials = (name) => {
    if (!name) return '??'
    return name.split(' ').map(n => n[0]).join('').toUpperCase().slice(0, 2)
  }

  if (loading) {
    return <div className="empty-state">Se încarcă...</div>
  }

  return (
    <div className="app-layout">
      <Sidebar onNavigate={onNavigate} active="trainer-clients" role="trainer" />

      <div className="main-content">
        <div className="page-header">
          <h2>Clienții mei</h2>
          <p className="subtitle">Gestionează colaborările active și solicitările.</p>
        </div>

        {/* Solicitari pending */}
        {pendingRequests.length > 0 && (
          <div className="card">
            <div className="card-header">
              <h3>Solicitări noi</h3>
              <span className="badge badge-pending">{pendingRequests.length} în așteptare</span>
            </div>
            {pendingRequests.map(request => (
              <div className="trainer-row" key={request.id}>
                <div className="trainer-avatar">{getInitials(request.clientName)}</div>
                <div className="trainer-info">
                  <div className="trainer-name">{request.clientName}</div>
                  <div className="trainer-spec">Obiectiv: {request.clientGoal || 'Nesetat'}</div>
                </div>
                <button 
                  className="btn-primary" 
                  style={{ padding: '6px 14px', fontSize: '13px', marginRight: '8px' }}
                  onClick={() => handleAccept(request.id)}
                >
                  Acceptă
                </button>
                <button 
                  className="btn-danger-sm"
                  onClick={() => handleReject(request.id)}
                >
                  Refuză
                </button>
              </div>
            ))}
          </div>
        )}

        {/* Clienti activi */}
        <div className="card">
          <div className="card-header">
            <h3>Clienți activi ({activeClients.length})</h3>
          </div>
          {activeClients.length === 0 ? (
            <div className="empty-state">Nu ai clienți activi momentan.</div>
          ) : (
            <table className="table">
              <thead>
                <tr>
                  <th>Client</th>
                  <th>Obiectiv</th>
                  <th></th>
                </tr>
              </thead>
              <tbody>
                {activeClients.map(client => (
                  <tr key={client.id}>
                    <td>
                      <div style={{ display: 'flex', alignItems: 'center', gap: '8px' }}>
                        <div className="trainer-avatar" style={{ width: '30px', height: '30px', fontSize: '11px' }}>
                          {getInitials(client.clientName)}
                        </div>
                        {client.clientName}
                      </div>
                    </td>
                    <td style={{ color: '#888', fontSize: '13px' }}>{client.clientGoal || 'Nesetat'}</td>
                    <td><button className="btn-secondary">Detalii</button></td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </div>

      </div>
    </div>
  )
}

export default TrainerClients
