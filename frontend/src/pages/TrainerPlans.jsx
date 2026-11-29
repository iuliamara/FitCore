import { LoadingState, InlineAlert, ErrorState } from '../components/feedback/Feedback'
import { useCallback, useState } from 'react'
import { useAuth } from '../auth/useAuth'
import { useAsyncResource } from '../hooks/useAsyncResource'
import { useFeedback } from '../hooks/useFeedback'
import api, { businessErrorMessage } from '../../api'

function TrainerPlans() {
  const { account } = useAuth()
  const { feedback, showError, showSuccess, clearFeedback } = useFeedback()

  const [selectedClientId, setSelectedClientId] = useState('')
  const [tipPlan, setTipPlan] = useState('Forță')
  const [exercitii, setExercitii] = useState([{ nume: '', serii: '', repetari: '' }])
  const load = useCallback(async signal => {
    const [clients, plans] = await Promise.all([api.get('/colaborari/trainer/'+account.id+'/accepted', { signal }), api.get('/plans/trainer/'+account.id, { signal })])
    return { clients: clients.data || [], plans: plans.data || [] }
  }, [account.id])
  const { data, loading, error: loadError, reload } = useAsyncResource(load, { clients: [], plans: [] })
  const { clients, plans } = data
  const clientId = selectedClientId || clients[0]?.clientId || ''
  const handleExerciseChange = (index, field, value) => setExercitii(previous => previous.map((item, idx) => idx === index ? { ...item, [field]: value } : item))
  const addExercise = () => setExercitii(previous => [...previous, { nume: '', serii: '', repetari: '' }])
  const removeExercise = index => setExercitii(previous => previous.filter((_, idx) => idx !== index))
  const handleSubmit = async () => {
    clearFeedback()
    const validExercises = exercitii.filter(ex => ex.nume.trim() && ex.serii && ex.repetari)
    if (!clientId) { showError('Selectează un client activ.'); return }
    if (!validExercises.length) { showError('Adaugă cel puțin un exercițiu valid.'); return }
    try {
      await api.post('/plans', { clientId: Number(clientId), tipPlan, exercitii: validExercises.map(ex => ({ nume: ex.nume, serii: Number(ex.serii), repetari: Number(ex.repetari) })) })
      showSuccess('Planul a fost creat cu succes.')
      setExercitii([{ nume: '', serii: '', repetari: '' }])
      await reload()
    } catch (error) { showError(businessErrorMessage(error, 'A apărut o eroare la salvare.')) }
  }
  if (loadError) return <ErrorState error={loadError} onRetry={reload} />
  if (loading) return <LoadingState />

  return (
    <>
        <div className="page-header">
          <h2>Planuri de antrenament</h2>
          <p className="subtitle">Creează și gestionează planuri personalizate pentru clienți.</p>
        </div>

        <div className="card">
          <div className="card-header">
            <h3>Creează plan nou</h3>
          </div>

          <div className="form-grid">
            <div className="form-group">
              <label htmlFor="trainerplans-field-1">Client</label>
              <select id="trainerplans-field-1" value={clientId} onChange={(e) => setSelectedClientId(e.target.value)}>
                <option value="">Selectează client</option>
                {clients.map((client) => (
                  <option key={client.clientId} value={client.clientId}>{client.clientName}</option>
                ))}
              </select>
            </div>
            <div className="form-group">
              <label htmlFor="trainerplans-field-2">Tip plan</label>
              <select id="trainerplans-field-2" value={tipPlan} onChange={(e) => setTipPlan(e.target.value)}>
                <option>Forță</option>
                <option>Cardio</option>
                <option>Tonifiere</option>
                <option>Personalizat</option>
              </select>
            </div>
          </div>

          <div className="exercises-box">
            <div style={{ fontSize: '13px', fontWeight: '500', marginBottom: '10px' }}>
              Exerciții planificate
            </div>
            {exercitii.map((item, index) => (
              <div className="exercise-row" key={index}>
                <div className="ex-number">{index + 1}</div>
                <input
                  className="exercise-input"
                  type="text"
                  placeholder="Nume exercițiu"
                  value={item.nume}
                  onChange={(e) => handleExerciseChange(index, 'nume', e.target.value)}
                />
                <input
                  className="exercise-input"
                  type="number"
                  placeholder="Serii"
                  value={item.serii}
                  onChange={(e) => handleExerciseChange(index, 'serii', e.target.value)}
                />
                <input
                  className="exercise-input"
                  type="number"
                  placeholder="Repetări"
                  value={item.repetari}
                  onChange={(e) => handleExerciseChange(index, 'repetari', e.target.value)}
                />
                <button className="btn-danger-sm" onClick={() => removeExercise(index)}>✕</button>
              </div>
            ))}
            <button className="btn-secondary" style={{ width: '100%', marginTop: '10px' }} onClick={addExercise}>
              + Adaugă exercițiu
            </button>
          </div>

          <InlineAlert tone={feedback?.tone}>{feedback?.text}</InlineAlert>


          <button className="btn-primary" style={{ marginTop: '4px' }} onClick={handleSubmit}>
            Finalizează plan
          </button>
        </div>

        <div className="card">
          <div className="card-header">
            <h3>Planuri create</h3>
          </div>
          <table className="table">
            <thead>
              <tr>
                <th>Client</th>
                <th>Tip plan</th>
                <th>Exerciții</th>
                <th>Status</th>
                <th></th>
              </tr>
            </thead>
            <tbody>
              {plans.map((plan) => (
                <tr key={plan.id}>
                  <td style={{ fontWeight: '500' }}>{plan.clientName}</td>
                  <td>{plan.tipPlan}</td>
                  <td>{plan.exercitiiCount} exerciții</td>
                  <td><span className="badge badge-active">{plan.status}</span></td>
                  <td><button className="btn-secondary">Vezi</button></td>
                </tr>
              ))}
              {!plans.length && (
                <tr>
                  <td colSpan="5" style={{ textAlign: 'center', color: '#666' }}>Nu există planuri create încă.</td>
                </tr>
              )}
            </tbody>
          </table>
        </div>
      </>
  );
}

export default TrainerPlans;
