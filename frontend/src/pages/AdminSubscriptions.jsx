import { LoadingState, InlineAlert, ErrorState } from '../components/feedback/Feedback'
import { useCallback, useState } from 'react'
import { useAsyncResource } from '../hooks/useAsyncResource'
import { useFeedback } from '../hooks/useFeedback'
import api, { businessErrorMessage } from '../../api'

function AdminSubscriptions() {
  const { feedback, showError, showSuccess, clearFeedback } = useFeedback()

  const [showForm, setShowForm] = useState(false)
  const [editingId, setEditingId] = useState(null)
  const [formData, setFormData] = useState({ denumire: '', pret: '', durataZile: 30, beneficii: '' })
  const load = useCallback(async signal => (await api.get('/abonamente/tipuri', { signal })).data, [])
  const { data: subscriptions, loading, error: loadError, reload } = useAsyncResource(load, [])
  const handleSubmit = async event => {
    event.preventDefault(); clearFeedback()
    const request = { denumire: formData.denumire, pret: parseFloat(formData.pret), durataZile: parseInt(formData.durataZile), beneficii: formData.beneficii }
    try {
      if (editingId) await api.put('/abonamente/'+editingId, request)
      else await api.post('/abonamente', request)
      setEditingId(null); setShowForm(false)
      setFormData({ denumire: '', pret: '', durataZile: 30, beneficii: '' })
      showSuccess('Abonamentul a fost salvat.'); await reload()
    } catch (error) { showError(businessErrorMessage(error, 'Nu s-a putut salva abonamentul.')) }
  }
  const startEdit = sub => { setEditingId(sub.id); setFormData({ denumire: sub.denumire, pret: sub.pret, durataZile: sub.durataZile, beneficii: sub.beneficii || '' }); setShowForm(true); window.scrollTo({ top: 0, behavior: 'smooth' }) }
  const handleActivate = async id => {
    clearFeedback()
    try { await api.put('/abonamente/'+id+'/activeaza'); showSuccess('Abonamentul a fost activat.'); await reload() }
    catch (error) { showError(businessErrorMessage(error, 'Abonamentul nu a putut fi activat.')) }
  }
  const handleArchive = async id => {
    clearFeedback()
    try { await api.put('/abonamente/'+id+'/arhiveaza'); showSuccess('Abonamentul a fost arhivat.'); await reload() }
    catch (error) { showError(businessErrorMessage(error, 'Abonamentul nu a putut fi arhivat.')) }
  }
  if (loadError) return <ErrorState error={loadError} onRetry={reload} />
  if (loading) return <LoadingState />

  return (
    <>
      <InlineAlert tone={feedback?.tone}>{feedback?.text}</InlineAlert>
        <div className="page-header">
          <h2>Gestionare abonamente</h2>
          <button className="btn-primary" onClick={() => {
            setShowForm(!showForm)
            setEditingId(null)
            setFormData({ denumire: '', pret: '', durataZile: 30, beneficii: '' })
          }}>
            {showForm ? 'Anulează' : '+ Adaugă tip nou'}
          </button>
        </div>

        {showForm && (
          <div className="card" style={{ marginBottom: '20px', border: editingId ? '1px solid #3b82f6' : 'none' }}>
            <h3>{editingId ? 'Editează Abonament' : 'Abonament Nou'}</h3>
            <form onSubmit={handleSubmit} className="form-grid" style={{ marginTop: '15px' }}>
              <div className="form-group">
                <label htmlFor="adminsubscriptions-field-1">Denumire</label>
                <input id="adminsubscriptions-field-1"
                  type="text"
                  required
                  value={formData.denumire}
                  onChange={e => setFormData({...formData, denumire: e.target.value})}
                />
              </div>
              <div className="form-group">
                <label htmlFor="adminsubscriptions-field-2">Preț (RON)</label>
                <input id="adminsubscriptions-field-2"
                  type="number"
                  required
                  value={formData.pret}
                  onChange={e => setFormData({...formData, pret: e.target.value})}
                />
              </div>
              <div className="form-group">
                <label htmlFor="adminsubscriptions-field-3">Durată (zile)</label>
                <input id="adminsubscriptions-field-3"
                  type="number"
                  required
                  value={formData.durataZile}
                  onChange={e => setFormData({...formData, durataZile: e.target.value})}
                />
              </div>
              <div className="form-group">
                <label htmlFor="adminsubscriptions-field-4">Beneficii</label>
                <input id="adminsubscriptions-field-4"
                  type="text"
                  value={formData.beneficii}
                  onChange={e => setFormData({...formData, beneficii: e.target.value})}
                />
              </div>
              <button type="submit" className="btn-primary" style={{ gridColumn: 'span 2' }}>
                {editingId ? 'Salvează Modificările' : 'Creează Abonament'}
              </button>
            </form>
          </div>
        )}

        <div className="card">
          <table className="table">
            <thead>
              <tr>
                <th>Denumire</th>
                <th>Preț</th>
                <th>Durată</th>
                <th>Beneficii</th>
                <th>Status</th>
                <th>Acțiuni</th>
              </tr>
            </thead>
            <tbody>
              {subscriptions.map((sub) => (
                <tr key={sub.id}>
                  <td><strong>{sub.denumire}</strong></td>
                  <td>{sub.pret} RON</td>
                  <td>{sub.durataZile} zile</td>
                  <td style={{ fontSize: '12px', color: '#666' }}>{sub.beneficii}</td>
                  <td>
                    <span className={`badge ${sub.esteActiv ? 'badge-active' : 'badge-archived'}`}>
                      {sub.esteActiv ? 'Activ' : 'Arhivat'}
                    </span>
                  </td>
                  <td>
                    <button className="btn-secondary" onClick={() => startEdit(sub)} style={{ marginRight: '5px' }}>
                      Editează
                    </button>
                    {sub.esteActiv ? (
                      <button className="btn-danger-sm" onClick={() => handleArchive(sub.id)}>
                        Arhivează
                      </button>
                    ) : (
                      <button className="btn-success" onClick={() => handleActivate(sub.id)}>
                        Activează
                      </button>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </>
  )
}

export default AdminSubscriptions
