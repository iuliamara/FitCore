import { Save, Target, UserRound } from 'lucide-react'
import { InlineAlert } from '../components/feedback/Feedback'
import { IconTile, MemberHeader } from '../components/member/MemberUI'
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
  const handleSave = async event => {
    event.preventDefault()
    if (saving) return
    if (weight <= 0 || height <= 0) { showError('Eroare: Greutatea și înălțimea trebuie să fie valori pozitive.'); return }
    setSaving(true); clearFeedback()
    try {
      await updateProfile({ nume: name, greutate: parseFloat(weight), inaltime: parseFloat(height), obiectiv: goal })
      showSuccess('Profil actualizat cu succes!')
    } catch { showError('A apărut o eroare la salvarea datelor pe server.') }
    finally { setSaving(false) }
  }

  return <div className="member-page">
    <MemberHeader icon={UserRound} title="Profilul meu" description="Actualizează datele personale și obiectivul tău de fitness." />
    {!weight && <InlineAlert tone="info">Completează greutatea și înălțimea pentru a finaliza configurarea contului.</InlineAlert>}
    <InlineAlert tone={feedback?.tone}>{feedback?.text}</InlineAlert>
    <form className="member-profile" onSubmit={handleSave} noValidate>
      <section className="member-panel member-form-panel" aria-labelledby="profile-details">
        <h3 id="profile-details"><IconTile icon={UserRound} /> Date personale</h3>
        <div className="form-grid">
          <div className="form-group">
            <label htmlFor="profile-field-1">Nume complet</label>
            <input id="profile-field-1" type="text" autoComplete="name" value={name} onChange={event => setName(event.target.value)} />
          </div>
          <div className="form-group">
            <label htmlFor="profile-field-2">Email</label>
            <input id="profile-field-2" type="email" value={account.email} disabled />
          </div>
        </div>
      </section>
      <section className="member-panel member-form-panel" aria-labelledby="profile-fitness">
        <h3 id="profile-fitness"><IconTile icon={Target} /> Date biometrice și obiectiv</h3>
        <div className="form-grid">
          <div className="form-group">
            <label htmlFor="profile-field-3">Greutate (kg)</label>
            <input id="profile-field-3" type="number" step="0.1" value={weight} onChange={event => setWeight(event.target.value)} />
          </div>
          <div className="form-group">
            <label htmlFor="profile-field-4">Înălțime (cm)</label>
            <input id="profile-field-4" type="number" value={height} onChange={event => setHeight(event.target.value)} />
          </div>
        </div>
        <div className="form-group">
          <label htmlFor="profile-field-5">Obiectiv fitness</label>
          <select id="profile-field-5" value={goal} onChange={event => setGoal(event.target.value)}>
            <option value="tonifiere">Tonifiere musculară</option>
            <option value="slabire">Slăbire</option>
            <option value="masa">Creștere masă musculară</option>
            <option value="conditie">Îmbunătățire condiție fizică</option>
          </select>
        </div>
      </section>
      <div className="member-profile-actions">
        <button type="submit" className="btn-primary member-action" disabled={saving}>
          <Save size={17} aria-hidden="true" />{saving ? 'Se salvează...' : 'Salvează modificări'}
        </button>
      </div>
    </form>
  </div>
}

export default Profile
