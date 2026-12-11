import { ClipboardList, Plus, Save, Trash2 } from 'lucide-react'
import { LoadingState, EmptyState, InlineAlert, ErrorState } from '../components/feedback/Feedback'
import { OperationsHeader, OperationsSection, OperationsTable } from '../components/operations/OperationsUI'
import { useCallback, useRef, useState } from 'react'
import { useAuth } from '../auth/useAuth'
import { useAsyncResource } from '../hooks/useAsyncResource'
import { useResourceEvents } from '../hooks/useResourceEvents'
import { useFeedback } from '../hooks/useFeedback'
import api, { businessErrorMessage } from '../../api'

function TrainerPlans() {
  const { account } = useAuth()
  const { feedback, showError, showSuccess, clearFeedback } = useFeedback()

  const [selectedClientId, setSelectedClientId] = useState('')
  const [tipPlan, setTipPlan] = useState('Forță')
  const [exercitii, setExercitii] = useState([{ id: 0, nume: '', serii: '', repetari: '' }])
  const nextExerciseId = useRef(1)
  const [saving, setSaving] = useState(false)
  const load = useCallback(async signal => {
    const [clients, plans] = await Promise.all([api.get('/colaborari/trainer/'+account.id+'/accepted', { signal }), api.get('/plans/trainer/'+account.id, { signal })])
    return { clients: clients.data || [], plans: plans.data || [] }
  }, [account.id])
  const { data, loading, error: loadError, reload, refresh } = useAsyncResource(load, { clients: [], plans: [] })
  useResourceEvents(refresh, 'plan-changed coaching-changed')
  const { clients, plans } = data
  const clientId = selectedClientId || clients[0]?.clientId || ''
  const handleExerciseChange = (index, field, value) => setExercitii(previous => previous.map((item, idx) => idx === index ? { ...item, [field]: value } : item))
  const addExercise = () => {
    const id = nextExerciseId.current++
    setExercitii(previous => [...previous, { id, nume: '', serii: '', repetari: '' }])
  }
  const removeExercise = index => setExercitii(previous => previous.filter((_, idx) => idx !== index))
  const handleSubmit = async event => {
    event.preventDefault()
    if (saving) return
    clearFeedback()
    const validExercises = exercitii.filter(ex => ex.nume.trim() && ex.serii && ex.repetari)
    if (!clientId) { showError('Selectează un client activ.'); return }
    if (!validExercises.length) { showError('Adaugă cel puțin un exercițiu valid.'); return }
    setSaving(true)
    try {
      await api.post('/plans', { clientId: Number(clientId), tipPlan, exercitii: validExercises.map(ex => ({ nume: ex.nume, serii: Number(ex.serii), repetari: Number(ex.repetari) })) })
      showSuccess('Planul a fost creat cu succes.')
      setExercitii([{ id: nextExerciseId.current++, nume: '', serii: '', repetari: '' }])
      await reload()
    } catch (error) { showError(businessErrorMessage(error, 'A apărut o eroare la salvare.')) }
    finally { setSaving(false) }
  }
  return <div className="ops-page">
    <OperationsHeader icon={ClipboardList} title="Planuri de antrenament" description="Prescrie exerciții și consultă planurile atribuite clienților." />
    {loadError ? <ErrorState error={loadError} onRetry={reload} /> : loading ? <LoadingState /> : <>
      <OperationsSection id="trainer-new-plan" title="Creează plan nou">
        <InlineAlert tone={feedback?.tone}>{feedback?.text}</InlineAlert>
        <form className="ops-form" noValidate onSubmit={handleSubmit} aria-busy={saving}>
          <div className="form-grid">
            <div className="form-group">
              <label htmlFor="trainerplans-field-1">Client</label>
              <select id="trainerplans-field-1" value={clientId} onChange={event => setSelectedClientId(event.target.value)}>
                <option value="">Selectează client</option>
                {clients.map(client => <option key={client.clientId} value={client.clientId}>{client.clientName}</option>)}
              </select>
            </div>
            <div className="form-group">
              <label htmlFor="trainerplans-field-2">Tip plan</label>
              <select id="trainerplans-field-2" value={tipPlan} onChange={event => setTipPlan(event.target.value)}>
                <option>Forță</option><option>Cardio</option><option>Tonifiere</option><option>Personalizat</option>
              </select>
            </div>
          </div>
          <fieldset className="ops-exercises">
            <legend>Exerciții planificate</legend>
            {exercitii.map((item, index) => <fieldset className="ops-exercise" key={item.id}>
              <legend>Exercițiul {index + 1}</legend>
              <div className="form-group">
                <label htmlFor={'exercise-name-' + item.id}>Nume exercițiu</label>
                <input id={'exercise-name-' + item.id} value={item.nume} onChange={event => handleExerciseChange(index, 'nume', event.target.value)} />
              </div>
              <div className="form-group">
                <label htmlFor={'exercise-sets-' + item.id}>Serii</label>
                <input id={'exercise-sets-' + item.id} type="number" value={item.serii} onChange={event => handleExerciseChange(index, 'serii', event.target.value)} />
              </div>
              <div className="form-group">
                <label htmlFor={'exercise-reps-' + item.id}>Repetări</label>
                <input id={'exercise-reps-' + item.id} type="number" value={item.repetari} onChange={event => handleExerciseChange(index, 'repetari', event.target.value)} />
              </div>
              <button type="button" className="btn-danger-sm ops-button" disabled={saving}
                aria-label={'Elimină exercițiul ' + (index + 1)} onClick={() => removeExercise(index)}>
                <Trash2 size={16} aria-hidden="true" />
              </button>
            </fieldset>)}
            <div className="ops-actions">
              <button type="button" className="btn-secondary ops-button" disabled={saving} onClick={addExercise}>
                <Plus size={16} aria-hidden="true" /> Adaugă exercițiu
              </button>
            </div>
          </fieldset>
          <div className="ops-actions">
            <button type="submit" className="btn-primary ops-button" disabled={saving}>
              <Save size={17} aria-hidden="true" /> {saving ? 'Se salvează…' : 'Finalizează plan'}
            </button>
          </div>
        </form>
      </OperationsSection>
      <OperationsSection id="trainer-created-plans" title="Planuri create">
        {plans.length ? <OperationsTable label="Planuri create" columns={['Client', 'Tip plan', 'Exerciții', 'Stare']}>
          {plans.map(plan => <tr key={plan.id}>
            <td className="ops-cell-title">{plan.clientName}</td><td>{plan.tipPlan}</td><td>{plan.exercitiiCount}</td>
            <td><span className={'badge ' + (plan.status?.toLocaleUpperCase('ro') === 'ACTIV' ? 'badge-active' : 'badge-basic')}>{plan.status}</span></td>
          </tr>)}
        </OperationsTable> : <EmptyState>Nu există planuri create încă.</EmptyState>}
      </OperationsSection>
    </>}
  </div>
}

export default TrainerPlans
