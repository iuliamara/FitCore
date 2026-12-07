import { useCallback, useRef, useState } from 'react'
import { LoadingState, EmptyState, InlineAlert, ErrorState } from '../components/feedback/Feedback'
import { useAsyncResource } from '../hooks/useAsyncResource'
import { useCatalogueEvents } from '../hooks/useCatalogueEvents'
import { useFeedback } from '../hooks/useFeedback'
import { useAuth } from '../auth/useAuth'
import { entitlementLabels, formatMoney, parseRonToBani, moneyInput } from '../utils/membership'
import api, { businessErrorMessage, getTipuriAbonament } from '../../api'

const emptyForm = () => ({ denumire: '', pret: '', durataZile: '30', beneficii: '', entitlements: [] })
export default function AdminSubscriptions() {
  const { account } = useAuth()
  const { feedback, showError, showSuccess, clearFeedback } = useFeedback()
  const [showForm, setShowForm] = useState(false)
  const [editingId, setEditingId] = useState(null)
  const [form, setForm] = useState(emptyForm)
  const [pending, setPending] = useState(false)
  const submitting = useRef(false)
  const load = useCallback(async signal => (await getTipuriAbonament({ signal })).data, [])
  const { data: offers, loading, error, reload, refresh } = useAsyncResource(load, [])
  useCatalogueEvents(refresh)
  const change = (field, value) => setForm(previous => ({ ...previous, [field]: value }))
  const toggleBenefit = code => setForm(previous => ({ ...previous, entitlements: previous.entitlements.includes(code)
    ? previous.entitlements.filter(item => item !== code) : [...previous.entitlements, code] }))
  const updateOffer = async (path, request) => {
    const terms = request && { ...request, denumire: request.denumire.trim(), entitlements: [...request.entitlements].sort() }
    const key = `fitcore.offer.update.${account.id}.${path}.${JSON.stringify(terms)}`
    const operationId = localStorage.getItem(key) || crypto.randomUUID()
    localStorage.setItem(key, operationId)
    await api.put(path, request, { headers: { 'Idempotency-Key': operationId } })
    localStorage.removeItem(key)
  }
  const submit = async event => {
    event.preventDefault()
    if (submitting.current || pending) return
    clearFeedback()
    let amount
    try { amount = parseRonToBani(form.pret) }
    catch (failure) { showError(failure.message); return }
    if (!/^[1-9]\d*$/.test(form.durataZile) || Number(form.durataZile) > 2147483647) { showError('Durata trebuie să fie un număr întreg pozitiv de zile.'); return }
    if (!form.entitlements.length) { showError('Selectează cel puțin un beneficiu structurat.'); return }
    const request = { denumire: form.denumire, pretBani: amount, moneda: 'RON', durataZile: Number(form.durataZile), beneficii: form.beneficii, entitlements: form.entitlements }
    submitting.current = true
    setPending(true)
    try {
      if (editingId) await updateOffer('/abonamente/' + editingId, request)
      else {
        const terms = JSON.stringify({ ...request, denumire: request.denumire.trim(), entitlements: [...request.entitlements].sort() })
        const key = `fitcore.offer.${account.id}.${terms}`
        const operationId = sessionStorage.getItem(key) || crypto.randomUUID()
        sessionStorage.setItem(key, operationId)
        await api.post('/abonamente', request, { headers: { 'Idempotency-Key': operationId } })
        sessionStorage.removeItem(key)
      }
      setEditingId(null); setShowForm(false); setForm(emptyForm())
      if (await reload()) showSuccess('Oferta a fost salvată. Condițiile perioadelor existente sunt păstrate.')
    } catch (failure) { showError(businessErrorMessage(failure, 'Oferta nu a putut fi salvată.')) }
    finally { submitting.current = false; setPending(false) }
  }
  const setAvailability = async (id, active) => {
    if (submitting.current) return
    submitting.current = true
    clearFeedback(); setPending(true)
    try {
      await updateOffer('/abonamente/' + id + (active ? '/activeaza' : '/arhiveaza'))
      if (await reload()) showSuccess(active ? 'Oferta a fost reactivată.' : 'Oferta a fost arhivată. Abonamentele existente sunt păstrate.')
    } catch (failure) { showError(businessErrorMessage(failure, 'Disponibilitatea ofertei nu a putut fi modificată.')) }
    finally { submitting.current = false; setPending(false) }
  }
  const edit = offer => {
    clearFeedback(); setEditingId(offer.id)
    setForm({ denumire: offer.denumire, pret: moneyInput(offer.pretBani), durataZile: String(offer.durataZile), beneficii: offer.beneficii || '', entitlements: [...offer.entitlements] })
    setShowForm(true)
  }
  if (error) return <ErrorState error={error} onRetry={reload} />
  if (loading) return <LoadingState />
  return <>
    <div className="page-header"><h2>Gestionare abonamente</h2>
      <button className="btn-primary" disabled={pending} onClick={() => { setEditingId(null); setForm(emptyForm()); setShowForm(true); clearFeedback() }}>+ Adaugă tip nou</button>
    </div>
    <InlineAlert tone="info">Modificările ofertelor se aplică achizițiilor viitoare. Prețul, durata și beneficiile perioadelor deja acordate rămân păstrate. Nu se înregistrează încasări.</InlineAlert>
    <InlineAlert tone={feedback?.tone}>{feedback?.text}</InlineAlert>
    {showForm && <div className="card">
      <h3>{editingId ? 'Editează oferta' : 'Ofertă nouă'}</h3>
      <form className="form-grid" onSubmit={submit} aria-busy={pending}>
        <div className="form-group"><label htmlFor="offer-name">Denumire</label><input id="offer-name" value={form.denumire} maxLength={255} required onChange={event => change('denumire', event.target.value)} /></div>
        <div className="form-group"><label htmlFor="offer-price">Preț (RON)</label><input id="offer-price" inputMode="decimal" value={form.pret} required onChange={event => change('pret', event.target.value)} /></div>
        <div className="form-group"><label htmlFor="offer-currency">Monedă</label><input id="offer-currency" value="RON" readOnly /></div>
        <div className="form-group"><label htmlFor="offer-duration">Durată (zile)</label><input id="offer-duration" type="number" min="1" step="1" value={form.durataZile} required onChange={event => change('durataZile', event.target.value)} /></div>
        <div className="form-group"><label htmlFor="offer-description">Descriere beneficii</label><input id="offer-description" maxLength={255} value={form.beneficii} onChange={event => change('beneficii', event.target.value)} /></div>
        <fieldset className="entitlement-options"><legend>Beneficii structurate</legend>{Object.entries(entitlementLabels).map(([code, label]) =>
          <label key={code}><input type="checkbox" checked={form.entitlements.includes(code)} onChange={() => toggleBenefit(code)} />{label}</label>)}</fieldset>
        <div className="membership-actions">
          <button className="btn-primary" disabled={pending} type="submit">{editingId ? 'Salvează modificările' : 'Creează oferta'}</button>
          <button className="btn-secondary" disabled={pending} type="button" onClick={() => { setShowForm(false); clearFeedback() }}>Renunță</button>
        </div>
      </form>
    </div>}
    <div className="card">{offers.length === 0 ? <EmptyState>Nu există oferte.</EmptyState> : <div className="table-scroll"><table className="table">
      <thead><tr><th>Denumire</th><th>Preț</th><th>Durată</th><th>Beneficii</th><th>Stare</th><th>Acțiuni</th></tr></thead>
      <tbody>{offers.map(offer => <tr key={offer.id}>
        <td>{offer.denumire}</td><td>{formatMoney(offer.pretBani, offer.moneda)}</td><td>{offer.durataZile} zile</td>
        <td>{offer.beneficii}<ul>{offer.entitlements.map(code => <li key={code}>{entitlementLabels[code]}</li>)}</ul></td>
        <td>{offer.necesitaRevizuire ? 'Necesită revizuire' : offer.esteActiv ? 'Disponibil' : 'Arhivat'}</td>
        <td><div className="membership-actions"><button className="btn-secondary" disabled={pending} onClick={() => edit(offer)}>Editează</button>
          <button className={offer.esteActiv ? 'btn-danger-sm' : 'btn-secondary'} disabled={pending}
            onClick={() => setAvailability(offer.id, !offer.esteActiv)}>{offer.esteActiv ? 'Arhivează' : 'Activează'}</button></div></td>
      </tr>)}</tbody>
    </table></div>}</div>
  </>
}
