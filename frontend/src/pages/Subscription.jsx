import { useState, useEffect } from 'react'
import axios from 'axios'
import Sidebar from '../components/Sidebar'

function Subscription({ onNavigate }) {
  const [subscriptionTypes, setSubscriptionTypes] = useState([])
  const [currentSubscription, setCurrentSubscription] = useState(null)
  const [loading, setLoading] = useState(true)
  const [buying, setBuying] = useState(false)
  const [message, setMessage] = useState('')

  const API_URL = 'http://localhost:8081/api/abonamente/tipuri'

  useEffect(() => {
    fetchData()
  }, [])

  const fetchData = async () => {
    try {
      setLoading(true)
      // 1. Preluăm tipurile de abonamente din backend-ul Java
      const typesResponse = await axios.get(API_URL)
      setSubscriptionTypes(typesResponse.data)

      // 2. Preluăm user-ul din localStorage pentru a obține clientId
      const storedUser = JSON.parse(localStorage.getItem('user'))
      if (storedUser && storedUser.id) {
        try {
          // 3. Verificăm dacă există un abonament activ în baza de date
          const activeResponse = await axios.get(`http://localhost:8081/api/abonamente/client/${storedUser.id}/activ`)
          if (activeResponse.status === 200) {
            setCurrentSubscription(activeResponse.data)
            // Actualizăm și localStorage cu datele reale din baza de date
            const updatedUser = { ...storedUser, abonamentActiv: activeResponse.data }
            localStorage.setItem('user', JSON.stringify(updatedUser))
          } else {
            setCurrentSubscription(null)
          }
        } catch {
          // Dacă nu există abonament activ, setăm null
          setCurrentSubscription(null)
        }
      }
    } catch (error) {
      console.error("Eroare la încărcarea datelor:", error)
    } finally {
      setLoading(false)
    }
  }

  const handleBuy = async (type) => {
    setBuying(true)
    setMessage('')
    const storedUser = JSON.parse(localStorage.getItem('user'))

    try {
      // 3. Trimitem cererea de activare abonament către backend[cite: 8]
      const response = await axios.post(`http://localhost:8081/api/abonamente/activeaza`, {
        clientId: storedUser.id,
        tipId: type.id
      })

      setCurrentSubscription(response.data)
      setMessage(`Abonament ${type.denumire} activat cu succes!`)
      
      // Actualizăm și obiectul user din localStorage
      const updatedUser = { ...storedUser, abonamentActiv: response.data }
      localStorage.setItem('user', JSON.stringify(updatedUser))
    } catch {
      setMessage('Eroare la activarea abonamentului. Reîncearcă.')
    } finally {
      setBuying(false)
    }
  }

  const formatDate = (dateStr) => {
    if (!dateStr) return '—'
    const d = new Date(dateStr)
    const MONTHS = ['Ian', 'Feb', 'Mar', 'Apr', 'Mai', 'Iun', 'Iul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec']
    return `${d.getDate()} ${MONTHS[d.getMonth()]} ${d.getFullYear()}`
  }

  return (
    <div className="app-layout">
      <Sidebar onNavigate={onNavigate} active="subscription" role="CLIENT"/>

      <div className="main-content">
        <div className="page-header">
          <h2>Abonamentul meu</h2>
          <p className="subtitle">Gestionează planul tău de acces la sală.</p>
        </div>

        {loading ? (
          <div className="empty-state">Se încarcă planurile...</div>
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

            <div className="card">
              <div className="card-header">
                <h3>Plan curent</h3>
                {currentSubscription 
                  ? <span className="badge badge-active">Activ</span> 
                  : <span className="badge badge-expired">Inactiv</span>}
              </div>

              {currentSubscription ? (
                <div className="current-plan">
                  <div className="plan-name">{currentSubscription.tip?.denumire || 'Abonament activ'}</div>
                  <div>
                    <div className="plan-price">{currentSubscription.tip?.pret || 'N/A'} RON</div>
                    <div className="plan-expires">Expiră la: {formatDate(currentSubscription.dataExpirare)}</div>
                  </div>
                </div>
              ) : (
                <div className="empty-state">Nu ai un abonament activ.</div>
              )}
            </div>

            <div className="plans-grid">
              {subscriptionTypes.map(type => {
                const isCurrent = currentSubscription?.tip?.id === type.id
                return (
                  <div className={`plan-card ${isCurrent ? 'plan-card-selected' : ''}`} key={type.id}>
                    {isCurrent && <div className="plan-current-badge">ACTIV</div>}
                    <div className="plan-card-name">{type.denumire}</div>
                    <div className="plan-card-price">{type.pret} RON</div>
                    <div className="plan-card-dur">/ {type.durataZile} zile</div>
                    <div className="plan-card-features">
                      {type.beneficii?.split(',').map((b, i) => (
                        <p key={i}>✓ {b.trim()}</p>
                      ))}
                    </div>
                    <button
                      className={isCurrent ? 'btn-primary' : 'btn-secondary'}
                      onClick={() => !isCurrent && handleBuy(type)}
                      disabled={isCurrent || buying}
                    >
                      {isCurrent ? 'Planul tău' : buying ? 'Se procesează...' : 'Selectează'}
                    </button>
                  </div>
                )
              })}
            </div>
          </>
        )}
      </div>
    </div>
  )
}

export default Subscription
