import { InlineAlert } from '../components/feedback/Feedback'
import { useEffect, useState } from 'react'
import { useAuth } from '../auth/useAuth'
import { useFeedback } from '../hooks/useFeedback'

function Profile() {
  const { account, updateProfile, finishRegistrationNavigation } = useAuth()
  useEffect(() => { finishRegistrationNavigation() }, [finishRegistrationNavigation])
  const [name, setName] = useState(account.nume || '')
  const [weight, setWeight] = useState(account.greutate || '')
  const [height, setHeight] = useState(account.inaltime || '')
  const [goal, setGoal] = useState(account.obiectiv || 'tonifiere')
  const [saving, setSaving] = useState(false)
  const { feedback, showError, showSuccess, clearFeedback } = useFeedback()
  const handleSave = async () => {
    if (weight <= 0 || height <= 0) { showError('Eroare: Greutatea și înălțimea trebuie să fie valori pozitive.'); return }
    setSaving(true); clearFeedback()
    try {
      await updateProfile({ nume: name, greutate: parseFloat(weight), inaltime: parseFloat(height), obiectiv: goal })
      showSuccess('Profil actualizat cu succes!')
    } catch { showError('A apărut o eroare la salvarea datelor pe server.') }
    finally { setSaving(false) }
  }

  return (
    <>
        <div className="page-header">
          <h2>Profilul meu</h2>
          <p className="subtitle">Date personale și obiective fitness.</p>
        </div>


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

              <InlineAlert tone={feedback?.tone}>{feedback?.text}</InlineAlert>

              <div className="form-grid">
                <div className="form-group">
                  <label htmlFor="profile-field-1">Nume complet</label>
                  <input id="profile-field-1" type="text" value={name} onChange={e => setName(e.target.value)} />
                </div>
                <div className="form-group">
                  <label htmlFor="profile-field-2">Email</label>
                  <input id="profile-field-2" type="email" value={account.email} disabled style={{ opacity: 0.6 }} />
                </div>
                <div className="form-group">
                  <label htmlFor="profile-field-3">Greutate (kg)</label>
                  <input id="profile-field-3" type="number" step="0.1" value={weight} onChange={e => setWeight(e.target.value)} />
                </div>
                <div className="form-group">
                  <label htmlFor="profile-field-4">Înălțime (cm)</label>
                  <input id="profile-field-4" type="number" value={height} onChange={e => setHeight(e.target.value)} />
                </div>
              </div>

              <div className="form-group">
                <label htmlFor="profile-field-5">Obiectiv fitness</label>
                <select id="profile-field-5" value={goal} onChange={e => setGoal(e.target.value)}>
                  <option value="tonifiere">Tonifiere musculară</option>
                  <option value="slabire">Slăbire</option>
                  <option value="masa">Creștere masă musculară</option>
                  <option value="conditie">Îmbunătățire condiție fizică</option>
                </select>
              </div>
            </div>

      </>
  )
}

export default Profile
