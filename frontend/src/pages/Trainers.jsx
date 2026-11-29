import { getCurrentUser, businessErrorMessage } from '../../api'
import { useState, useEffect } from 'react'
import Sidebar from '../components/Sidebar'
import { getAntrenori, getAntrenorActiv, solicitaAntrenor, getPendingTrainerIds } from '../../api'

function Trainers({ onNavigate }) {
  const [trainers, setTrainers] = useState([])
  const [currentTrainer, setCurrentTrainer] = useState(null)
  const [loading, setLoading] = useState(true)
  const [message, setMessage] = useState('')
  const [pendingTrainerIds, setPendingTrainerIds] = useState([])

  useEffect(() => {
    fetchData()
  }, [])

  const fetchData = async () => {
    try {
      setLoading(true)
      const storedUser = getCurrentUser()
      if (!storedUser) return

      const trainersResponse = await getAntrenori()
      setTrainers(trainersResponse.data)

      const collabResponse = await getAntrenorActiv(storedUser.id)
      if (collabResponse.data) {
        setCurrentTrainer(collabResponse.data)
      }

      const pendingRes = await getPendingTrainerIds(storedUser.id)
      if (pendingRes.data) {
        setPendingTrainerIds(pendingRes.data)
      }
    } catch (error) {
      console.error("Eroare la încărcarea datelor:", error)
    } finally {
      setLoading(false)
    }
  }

  const handleRequest = async (trainer) => {
    setMessage('')
    const storedUser = getCurrentUser()
    if (!storedUser) return

    try {
      await solicitaAntrenor(trainer.id)
      // Reload pending trainer IDs din backend
      const pendingRes = await getPendingTrainerIds(storedUser.id)
      setPendingTrainerIds(pendingRes.data || [])
      setMessage(`Cerere trimisă cu succes către ${trainer.nume}!`)
    } catch (error) {
      console.error('Error:', error)
      setMessage(businessErrorMessage(error, 'A apărut o eroare.'))
    }
  }

  const getInitials = (name) => {
    if (!name) return '??'
    return name.split(' ').map(n => n[0]).join('').toUpperCase().slice(0, 2)
  }

  return (
    <div className="app-layout">
      {/* Sidebar setat pe rolul de CLIENT[cite: 9, 18] */}
      <Sidebar onNavigate={onNavigate} active="trainers" role="CLIENT" />

      <div className="main-content">
        <div className="page-header">
          <h2>Echipa de antrenori</h2>
          <p className="subtitle">Solicită un antrenor personal pentru îndrumare dedicată.</p>
        </div>

        {loading ? (
          <div className="empty-state">Se încarcă antrenorii...</div>
        ) : (
          <>
            {message && (
              <div style={{
                background: message.includes('succes') ? '#e1f5ee' : '#fcebeb',
                color: message.includes('succes') ? '#0f6e56' : '#a32d2d',
                padding: '10px 14px', borderRadius: '8px', fontSize: '13px', marginBottom: '16px'
              }}>
                {message}
              </div>
            )}

            {/* Secțiune pentru antrenorul alocat deja[cite: 17] */}
            {currentTrainer && (
              <div className="card">
                <div className="card-header">
                  <h3>Antrenorul meu</h3>
                  <span className="badge badge-active">Colaborare activă</span>
                </div>
                <div className="trainer-row">
                  <div className="trainer-avatar">
                    {getInitials(currentTrainer.numeAntrenor)}
                  </div>
                  <div className="trainer-info">
                    <div className="trainer-name">{currentTrainer.numeAntrenor}</div>
                    <div className="trainer-spec">Specializare: {currentTrainer.specializare || 'Fitness'}</div>
                  </div>
                </div>
              </div>
            )}

            {/* Lista tuturor antrenorilor din baza de date[cite: 1, 5, 17] */}
            <div className="card">
              <div className="card-header">
                <h3>Antrenori disponibili</h3>
              </div>

              {trainers.length === 0 ? (
                <div className="empty-state">Nu există antrenori înregistrați momentan.</div>
              ) : (
                trainers.map(trainer => {
                  const isCurrent = currentTrainer?.trainerId === trainer.id
                  const isPending = pendingTrainerIds.includes(trainer.id)
                  return (
                    <div className="trainer-row" key={trainer.id}>
                      <div className="trainer-avatar">{getInitials(trainer.nume)}</div>
                      <div className="trainer-info">
                        <div className="trainer-name">{trainer.nume}</div>
                        <div className="trainer-spec">{trainer.specializare || 'Antrenor personal'}</div>
                      </div>
                      {isCurrent ? (
                        <span className="badge badge-active">Antrenorul meu</span>
                      ) : isPending ? (
                        <span className="badge badge-pending">Solicitat</span>
                      ) : (
                        <button
                          className="btn-secondary"
                          onClick={() => handleRequest(trainer)}
                        >
                          Solicită
                        </button>
                      )}
                    </div>
                  )
                })
              )}
            </div>
          </>
        )}
      </div>
    </div>
  )
}

export default Trainers
