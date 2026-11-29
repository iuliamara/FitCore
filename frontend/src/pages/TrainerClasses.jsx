import { LoadingState, InlineAlert, ErrorState } from '../components/feedback/Feedback'
import { useCallback, useState } from 'react'
import { useAuth } from '../auth/useAuth'
import { useAsyncResource } from '../hooks/useAsyncResource'
import { useFeedback } from '../hooks/useFeedback'
import api, { businessErrorMessage } from '../../api'

function TrainerClasses() {
  const { account } = useAuth()
  const { feedback, showError, showSuccess, clearFeedback } = useFeedback()

  const [saving, setSaving] = useState(false)
  const [form, setForm] = useState({ tip: 'Cycling', capacitateMaxima: 12, data: new Date().toISOString().slice(0, 10), ora: '07:00' })
  const load = useCallback(async signal => (await api.get('/clase', { params: { trainerId: account.id }, signal })).data, [account.id])
  const { data: classes, loading, error: loadError, reload, updateData } = useAsyncResource(load, [])
  const handleChange = (field, value) => setForm(previous => ({ ...previous, [field]: value }))
  const handleSave = async () => {
    setSaving(true); clearFeedback()
    try {
      await api.post('/clase', { tip: form.tip, capacitateMaxima: Number(form.capacitateMaxima), dataOra: `${form.data}T${form.ora}:00` })
      await reload()
      showSuccess('Clasa a fost creată cu succes!')
    } catch (error) { showError(businessErrorMessage(error, 'Eroare la creare. Încearcă din nou.')) }
    finally { setSaving(false) }
  }
  const handleDelete = async id => {
    clearFeedback()
    try {
      await api.delete('/clase/'+id)
      updateData(previous => previous.filter(cls => cls.id !== id))
      showSuccess('Clasa a fost ștearsă.')
    } catch (error) { showError(businessErrorMessage(error, 'Eroare la ștergere. Încearcă din nou.')) }
  }
  const formatLocalDate = (value) => {
    const date = new Date(value)
    return `${date.toLocaleDateString('ro-RO', { weekday: 'short' })}, ${date.toLocaleDateString('ro-RO', { day: '2-digit', month: 'short' })}`
  }
  if (loadError) return <ErrorState error={loadError} onRetry={reload} />

  return (
    <>
        <div className="page-header">
          <h2>Gestionare clase</h2>
          <p className="subtitle">Programează și administrează clasele de grup.</p>
        </div>

        <InlineAlert tone={feedback?.tone}>{feedback?.text}</InlineAlert>

        <div className="card">
          <div className="card-header">
            <h3>Adaugă clasă nouă</h3>
          </div>
          <div className="form-grid">
            <div className="form-group">
              <label htmlFor="trainerclasses-field-1">Tip clasă</label>
              <select id="trainerclasses-field-1" value={form.tip} onChange={(e) => handleChange('tip', e.target.value)}>
                <option>Cycling</option>
                <option>Aerobic</option>
                <option>Yoga</option>
                <option>Pilates</option>
                <option>HIIT</option>
              </select>
            </div>
            <div className="form-group">
              <label htmlFor="trainerclasses-field-2">Capacitate maximă</label>
              <input id="trainerclasses-field-2"
                type="number"
                min="1"
                value={form.capacitateMaxima}
                onChange={(e) => handleChange('capacitateMaxima', e.target.value)}
              />
            </div>
            <div className="form-group">
              <label htmlFor="trainerclasses-field-3">Data</label>
              <input id="trainerclasses-field-3"
                type="date"
                value={form.data}
                onChange={(e) => handleChange('data', e.target.value)}
              />
            </div>
            <div className="form-group">
              <label htmlFor="trainerclasses-field-4">Ora începere</label>
              <input id="trainerclasses-field-4"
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
            <LoadingState>Se încarcă clasele...</LoadingState>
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
      </>
  )
}

export default TrainerClasses
