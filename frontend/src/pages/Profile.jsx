import { useState, useEffect } from 'react'
import axios from 'axios'
import Sidebar from '../components/Sidebar'

function Profile({ onNavigate }) {
  const [user, setUser] = useState(null)
  const [name, setName] = useState('')
  const [email, setEmail] = useState('')
  const [weight, setWeight] = useState('')
  const [height, setHeight] = useState('')
  const [goal, setGoal] = useState('tonifiere')
  const [loading, setLoading] = useState(true)
  const [saving, setSaving] = useState(false)
  const [message, setMessage] = useState('')

  useEffect(() => {
    // Preluăm user-ul salvat în localStorage la Login/SignUp
    const storedUser = JSON.parse(localStorage.getItem('user'))
    if (storedUser) {
      setUser(storedUser)
      setName(storedUser.nume || '')
      setEmail(storedUser.email || '')
      setWeight(storedUser.greutate || '')
      setHeight(storedUser.inaltime || '')
      setGoal(storedUser.obiectiv || 'tonifiere')
    }
    setLoading(false)
  }, [])

  const handleSave = async () => {
    if (weight <= 0 || height <= 0) {
      setMessage('Eroare: Greutatea și înălțimea trebuie să fie valori pozitive.')
      return
    }

    setSaving(true)
    setMessage('')

    try {
      // Trimitem obiectul complet la backend pentru update
      const response = await axios.put('http://localhost:8081/api/auth/update-profile', {
        ...user,
        nume: name,
        greutate: parseFloat(weight),
        inaltime: parseFloat(height),
        obiectiv: goal
      })

      // Actualizăm și starea locală și localStorage
      localStorage.setItem('user', JSON.stringify(response.data))
      setUser(response.data)
      setMessage('Profil actualizat cu succes!')
    } catch {
      setMessage('A apărut o eroare la salvarea datelor pe server.')
    } finally {
      setSaving(false)
    }
  }

  return (
    <div className="app-layout">
      <Sidebar onNavigate={onNavigate} active="profile" role="CLIENT" />
      <div className="main-content">
        <div className="page-header">
          <h2>Profilul meu</h2>
          <p className="subtitle">Date personale și obiective fitness.</p>
        </div>

        {loading ? (
          <div className="empty-state">Se încarcă profilul...</div>
        ) : (
          <>
            {(!weight || weight === 0) && (
              <div style={{ background: '#fff4e5', color: '#663c00', padding: '16px', borderRadius: '8px', marginBottom: '20px', borderLeft: '5px solid #ffa117', fontSize: '14px' }}>
                👋 <strong>Bine ai venit!</strong> Te rugăm să îți completezi greutatea și înălțimea pentru a finaliza configurarea contului.
              </div>
            )}

            <div className="card">
              <div className="card-header">
                <h3>Date biometrice</h3>
                <button className="btn-primary" onClick={handleSave} disabled={saving} style={{ opacity: saving ? 0.7 : 1 }}>
                  {saving ? 'Se salvează...' : 'Salvează modificări'}
                </button>
              </div>

              {message && (
                <div style={{ background: message.includes('succes') ? '#e1f5ee' : '#fcebeb', color: message.includes('succes') ? '#0f6e56' : '#a32d2d', padding: '10px 14px', borderRadius: '8px', fontSize: '13px', marginBottom: '12px' }}>
                  {message}
                </div>
              )}

              <div className="form-grid">
                <div className="form-group">
                  <label>Nume complet</label>
                  <input type="text" value={name} onChange={e => setName(e.target.value)} />
                </div>
                <div className="form-group">
                  <label>Email</label>
                  <input type="email" value={email} disabled style={{ opacity: 0.6 }} />
                </div>
                <div className="form-group">
                  <label>Greutate (kg)</label>
                  <input type="number" step="0.1" value={weight} onChange={e => setWeight(e.target.value)} />
                </div>
                <div className="form-group">
                  <label>Înălțime (cm)</label>
                  <input type="number" value={height} onChange={e => setHeight(e.target.value)} />
                </div>
              </div>

              <div className="form-group">
                <label>Obiectiv fitness</label>
                <select value={goal} onChange={e => setGoal(e.target.value)}>
                  <option value="tonifiere">Tonifiere musculară</option>
                  <option value="slabire">Slăbire</option>
                  <option value="masa">Creștere masă musculară</option>
                  <option value="conditie">Îmbunătățire condiție fizică</option>
                </select>
              </div>
            </div>
          </>
        )}
      </div>
    </div>
  )
}

export default Profile
