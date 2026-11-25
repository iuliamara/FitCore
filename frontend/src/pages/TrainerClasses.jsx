import { useState, useEffect } from 'react'
import axios from 'axios'
import Sidebar from '../components/Sidebar'

function TrainerClasses({ onNavigate }) {
  const [classes, setClasses] = useState([])
  const [loading, setLoading] = useState(true)
  const [saving, setSaving] = useState(false)
  const [message, setMessage] = useState('')
  const [form, setForm] = useState({
    tip: 'Cycling',
    capacitateMaxima: 12,
    data: new Date().toISOString().slice(0, 10),
    ora: '07:00'
  })

  useEffect(() => {
    fetchClasses()
  }, [])

  const fetchClasses = async () => {
    try {
      setLoading(true)
      const user = JSON.parse(localStorage.getItem('user'))
      const trainerId = user?.id
      
      if (trainerId) {
        // Fetch only this trainer's classes
        const response = await axios.get(`http://localhost:8081/api/clase?trainerId=${trainerId}`)
        setClasses(response.data)
      } else {
        setMessage('Eroare: Nu s-a putut obține ID-ul antrenorului.')
      }
    } catch (error) {
      console.error('Eroare la încărcarea claselor:', error)
      setMessage('Nu s-au putut încărca clasele.')
    } finally {
      setLoading(false)
    }
  }

  const handleChange = (field, value) => {
    setForm(prev => ({ ...prev, [field]: value }))
  }

  const handleSave = async () => {
    setSaving(true)
    setMessage('')

    try {
      const user = JSON.parse(localStorage.getItem('user'))
      const trainerId = user?.id
      
      if (!trainerId) {
        setMessage('Eroare: Nu s-a putut obține ID-ul antrenorului.')
        setSaving(false)
        return
      }

      const dataOra = `${form.data}T${form.ora}:00`
      await axios.post('http://localhost:8081/api/clase', {
        tip: form.tip,
        capacitateMaxima: Number(form.capacitateMaxima),
        dataOra,
        trainerId: trainerId
      })

      await fetchClasses()
      setMessage('Clasa a fost creată cu succes!')
    } catch (error) {
      console.error('Eroare la salvarea clasei:', error)
      setMessage('Eroare la creare. Încearcă din nou.')
    } finally {
      setSaving(false)
    }
  }

  const handleDelete = async (id) => {
    try {
      await axios.delete(`http://localhost:8081/api/clase/${id}`)
      setClasses(prev => prev.filter(clasa => clasa.id !== id))
      setMessage('Clasa a fost ștearsă.')
    } catch (error) {
      console.error('Eroare la ștergerea clasei:', error)
      setMessage('Eroare la ștergere. Încearcă din nou.')
    }
  }

  const formatLocalDate = (value) => {
    const date = new Date(value)
    return `${date.toLocaleDateString('ro-RO', { weekday: 'short' })}, ${date.toLocaleDateString('ro-RO', { day: '2-digit', month: 'short' })}`
  }

  return (
    <div className="app-layout">
      <Sidebar onNavigate={onNavigate} active="trainer-classes" role="trainer" />

      <div className="main-content">
        <div className="page-header">
          <h2>Gestionare clase</h2>
          <p className="subtitle">Programează și administrează clasele de grup.</p>
        </div>

        {message && (
          <div style={{
            background: message.includes('succes') ? '#e1f5ee' : '#fcebeb',
            color: message.includes('succes') ? '#0f6e56' : '#a32d2d',
            padding: '10px 14px',
            borderRadius: '8px',
            fontSize: '13px',
            marginBottom: '16px'
          }}>
            {message}
          </div>
        )}

        <div className="card">
          <div className="card-header">
            <h3>Adaugă clasă nouă</h3>
          </div>
          <div className="form-grid">
            <div className="form-group">
              <label>Tip clasă</label>
              <select value={form.tip} onChange={(e) => handleChange('tip', e.target.value)}>
                <option>Cycling</option>
                <option>Aerobic</option>
                <option>Yoga</option>
                <option>Pilates</option>
                <option>HIIT</option>
              </select>
            </div>
            <div className="form-group">
              <label>Capacitate maximă</label>
              <input
                type="number"
                min="1"
                value={form.capacitateMaxima}
                onChange={(e) => handleChange('capacitateMaxima', e.target.value)}
              />
            </div>
            <div className="form-group">
              <label>Data</label>
              <input
                type="date"
                value={form.data}
                onChange={(e) => handleChange('data', e.target.value)}
              />
            </div>
            <div className="form-group">
              <label>Ora începere</label>
              <input
                type="time"
                value={form.ora}
                onChange={(e) => handleChange('ora', e.target.value)}
              />
            </div>
          </div>
          <button
            className="btn-primary"
            style={{ fontSize: '13px', padding: '8px 20px' }}
            onClick={handleSave}
            disabled={saving}
          >
            {saving ? 'Se salvează...' : 'Salvează clasa'}
          </button>
        </div>

        <div className="card">
          <div className="card-header">
            <h3>Clasele mele programate</h3>
          </div>
          {loading ? (
            <div className="empty-state">Se încarcă clasele...</div>
          ) : (
            <table className="table">
              <thead>
                <tr>
                  <th>Tip</th>
                  <th>Data</th>
                  <th>Oră</th>
                  <th>Locuri</th>
                  <th>Status</th>
                  <th></th>
                </tr>
              </thead>
              <tbody>
                {classes.length === 0 ? (
                  <tr>
                    <td colSpan="6" className="empty-state">Nu există clase programate.</td>
                  </tr>
                ) : classes.map((cls) => {
                  const dataObject = new Date(cls.dataOra)
                  const isPast = dataObject < new Date()
                  const status = isPast ? 'Trecută' : 'Programată'

                  return (
                    <tr key={cls.id}>
                      <td style={{ fontWeight: '500' }}>{cls.tip}</td>
                      <td>{formatLocalDate(cls.dataOra)}</td>
                      <td>{dataObject.toLocaleTimeString('ro-RO', { hour: '2-digit', minute: '2-digit' })}</td>
                      <td>{cls.locuriDisponibile}/{cls.capacitateMaxima}</td>
                      <td>
                        <span className={isPast ? 'badge badge-expired' : 'badge badge-active'}>
                          {status}
                        </span>
                      </td>
                      <td>
                        <button
                          className="btn-danger-sm"
                          onClick={() => handleDelete(cls.id)}
                        >
                          Șterge
                        </button>
                      </td>
                    </tr>
                  )
                })}
              </tbody>
            </table>
          )}
        </div>
      </div>
    </div>
  )
}

export default TrainerClasses
