import { CalendarDays, Plus, Trash2 } from 'lucide-react'
import { LoadingState, EmptyState, InlineAlert, ErrorState } from '../components/feedback/Feedback'
import { OperationsHeader, OperationsSection, OperationsTable } from '../components/operations/OperationsUI'
import { useCallback, useState } from 'react'
import { useAuth } from '../auth/useAuth'
import { useAsyncResource } from '../hooks/useAsyncResource'
import { useResourceEvents } from '../hooks/useResourceEvents'
import { useFeedback } from '../hooks/useFeedback'
import api, { businessErrorMessage } from '../../api'

function TrainerClasses() {
  const { account } = useAuth()
  const { feedback, showError, showSuccess, clearFeedback } = useFeedback()

  const [saving, setSaving] = useState(false)
  const [deletingId, setDeletingId] = useState(null)
  const [form, setForm] = useState({ tip: 'Cycling', capacitateMaxima: 12, data: new Date().toISOString().slice(0, 10), ora: '07:00' })
  const load = useCallback(async signal => (await api.get('/clase', { params: { trainerId: account.id }, signal })).data, [account.id])
  const { data: classes, loading, error: loadError, reload, refresh, updateData } = useAsyncResource(load, [])
  useResourceEvents(refresh, 'classes-changed')
  const handleChange = (field, value) => setForm(previous => ({ ...previous, [field]: value }))
  const handleSave = async event => {
    event.preventDefault()
    if (saving || deletingId != null) return
    setSaving(true); clearFeedback()
    try {
      await api.post('/clase', { tip: form.tip, capacitateMaxima: Number(form.capacitateMaxima), dataOra: `${form.data}T${form.ora}:00` })
      await reload()
      showSuccess('Clasa a fost creată cu succes!')
    } catch (error) { showError(businessErrorMessage(error, 'Eroare la creare. Încearcă din nou.')) }
    finally { setSaving(false) }
  }
  const handleDelete = async id => {
    if (saving || deletingId != null) return
    setDeletingId(id)
    clearFeedback()
    try {
      await api.delete('/clase/'+id)
      updateData(previous => previous.filter(cls => cls.id !== id))
      showSuccess('Clasa a fost ștearsă.')
    } catch (error) { showError(businessErrorMessage(error, 'Eroare la ștergere. Încearcă din nou.')) }
    finally { setDeletingId(null) }
  }
  const formatLocalDate = (value) => {
    const date = new Date(value)
    return `${date.toLocaleDateString('ro-RO', { weekday: 'short' })}, ${date.toLocaleDateString('ro-RO', { day: '2-digit', month: 'short' })}`
  }
  return <div className="ops-page">
    <OperationsHeader icon={CalendarDays} title="Gestionare clase" description="Programează clase de grup și verifică locurile disponibile." />
    <InlineAlert tone={feedback?.tone}>{feedback?.text}</InlineAlert>
    {loadError ? <ErrorState error={loadError} onRetry={reload} /> : <>
      <OperationsSection id="trainer-new-class" title="Adaugă clasă nouă">
        <form className="ops-form" noValidate onSubmit={handleSave} aria-busy={saving}>
          <div className="form-grid">
            <div className="form-group">
              <label htmlFor="trainerclasses-field-1">Tip clasă</label>
              <select id="trainerclasses-field-1" value={form.tip} onChange={event => handleChange('tip', event.target.value)}>
                <option>Cycling</option><option>Aerobic</option><option>Yoga</option><option>Pilates</option><option>HIIT</option>
              </select>
            </div>
            <div className="form-group">
              <label htmlFor="trainerclasses-field-2">Capacitate maximă</label>
              <input id="trainerclasses-field-2" type="number" min="1" value={form.capacitateMaxima} onChange={event => handleChange('capacitateMaxima', event.target.value)} />
            </div>
            <div className="form-group">
              <label htmlFor="trainerclasses-field-3">Data</label>
              <input id="trainerclasses-field-3" type="date" value={form.data} onChange={event => handleChange('data', event.target.value)} />
            </div>
            <div className="form-group">
              <label htmlFor="trainerclasses-field-4">Ora începerii</label>
              <input id="trainerclasses-field-4" type="time" value={form.ora} onChange={event => handleChange('ora', event.target.value)} />
            </div>
          </div>
          <div className="ops-actions">
            <button type="submit" className="btn-primary ops-button" disabled={saving || deletingId != null}>
              <Plus size={17} aria-hidden="true" /> {saving ? 'Se salvează…' : 'Salvează clasa'}
            </button>
          </div>
        </form>
      </OperationsSection>
      <OperationsSection id="trainer-scheduled-classes" title="Clasele mele programate">
        {loading ? <LoadingState>Se încarcă clasele...</LoadingState> : classes.length === 0 ? <EmptyState>Nu există clase programate.</EmptyState>
          : <OperationsTable label="Clase programate" columns={['Tip', 'Data', 'Ora', 'Locuri disponibile', 'Stare', 'Acțiuni']}>
            {classes.map(group => {
              const date = new Date(group.dataOra)
              const isPast = date < new Date()
              return <tr key={group.id}>
                <td className="ops-cell-title">{group.tip}</td>
                <td>{formatLocalDate(group.dataOra)}</td>
                <td className="ops-number">{date.toLocaleTimeString('ro-RO', { hour: '2-digit', minute: '2-digit' })}</td>
                <td className="ops-number">{group.locuriDisponibile}/{group.capacitateMaxima}</td>
                <td><span className={'badge ' + (isPast ? 'badge-basic' : 'badge-active')}>{isPast ? 'Trecută' : 'Programată'}</span></td>
                <td>
                  <button type="button" className="btn-danger-sm ops-button" disabled={saving || deletingId != null} onClick={() => handleDelete(group.id)}>
                    <Trash2 size={16} aria-hidden="true" /> {deletingId === group.id ? 'Se șterge…' : 'Șterge'}
                  </button>
                </td>
              </tr>
            })}
          </OperationsTable>}
      </OperationsSection>
    </>}
  </div>
}

export default TrainerClasses
