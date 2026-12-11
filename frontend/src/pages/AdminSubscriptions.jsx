import { useCallback, useEffect, useRef, useState } from 'react'
import { Archive, Pencil, Plus, RotateCcw, Ticket } from 'lucide-react'
import { LoadingState, EmptyState, InlineAlert, ErrorState } from '../components/feedback/Feedback'
import { OperationsHeader, OperationsSection, OperationsTable } from '../components/operations/OperationsUI'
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
  const nameInput = useRef(null)
  useEffect(() => {
    if (showForm) nameInput.current?.focus()
  }, [showForm, editingId])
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
  return <div className="ops-page">
    <OperationsHeader icon={Ticket} title="Gestionare abonamente" description="Administrează prețurile, durata și beneficiile ofertelor.">
      <button type="button" className="btn-primary ops-button" disabled={pending || loading || Boolean(error)}
        onClick={() => { setEditingId(null); setForm(emptyForm()); setShowForm(true); clearFeedback() }}>
        <Plus size={17} aria-hidden="true" /> Adaugă tip nou
      </button>
    </OperationsHeader>
    <InlineAlert tone="info">Modificările ofertelor se aplică achizițiilor viitoare. Prețul, durata și beneficiile perioadelor deja acordate rămân păstrate.</InlineAlert>
    <InlineAlert tone={feedback?.tone}>{feedback?.text}</InlineAlert>
    {showForm && <OperationsSection id="offer-editor" title={editingId ? 'Editează oferta' : 'Ofertă nouă'}>
      <form className="ops-form" onSubmit={submit} aria-busy={pending}>
        <div className="form-grid">
          <div className="form-group">
            <label htmlFor="offer-name">Denumire</label>
            <input ref={nameInput} id="offer-name" value={form.denumire} maxLength={255} required onChange={event => change('denumire', event.target.value)} />
          </div>
          <div className="form-group">
            <label htmlFor="offer-price">Preț (RON)</label>
            <input id="offer-price" inputMode="decimal" value={form.pret} required onChange={event => change('pret', event.target.value)} />
          </div>
          <div className="form-group">
            <label htmlFor="offer-currency">Monedă</label>
            <input id="offer-currency" value="RON" readOnly />
          </div>
          <div className="form-group">
            <label htmlFor="offer-duration">Durată (zile)</label>
            <input id="offer-duration" type="number" min="1" step="1" value={form.durataZile} required onChange={event => change('durataZile', event.target.value)} />
          </div>
          <div className="form-group">
            <label htmlFor="offer-description">Descriere beneficii</label>
            <input id="offer-description" maxLength={255} value={form.beneficii} onChange={event => change('beneficii', event.target.value)} />
          </div>
        </div>
        <fieldset className="entitlement-options ops-entitlements"><legend>Beneficii structurate</legend>{Object.entries(entitlementLabels).map(([code, label]) =>
          <label key={code}><input type="checkbox" checked={form.entitlements.includes(code)} onChange={() => toggleBenefit(code)} />{label}</label>)}</fieldset>
        <div className="ops-actions">
          <button className="btn-primary ops-button" disabled={pending} type="submit">{editingId ? 'Salvează modificările' : 'Creează oferta'}</button>
          <button className="btn-secondary ops-button" disabled={pending} type="button" onClick={() => { setShowForm(false); clearFeedback() }}>Renunță</button>
        </div>
      </form>
    </OperationsSection>}
    <OperationsSection id="admin-offer-catalogue" title="Catalog de oferte">
      {error ? <ErrorState error={error} onRetry={reload} /> : loading ? <LoadingState /> : offers.length === 0 ? <EmptyState>Nu există oferte.</EmptyState>
        : <OperationsTable label="Catalog de oferte" columns={['Denumire', 'Preț', 'Durată', 'Beneficii', 'Stare', 'Acțiuni']}>
          {offers.map(offer => <tr key={offer.id}>
            <td className="ops-cell-title">{offer.denumire}</td><td className="ops-number">{formatMoney(offer.pretBani, offer.moneda)}</td><td>{offer.durataZile} zile</td>
            <td>{offer.beneficii}{offer.entitlements.length > 0 && <ul className="ops-benefits">{offer.entitlements.map(code => <li key={code}>{entitlementLabels[code]}</li>)}</ul>}</td>
            <td><span className={'badge ' + (offer.necesitaRevizuire ? 'badge-pending' : offer.esteActiv ? 'badge-active' : 'badge-basic')}>
              {offer.necesitaRevizuire ? 'Necesită revizuire' : offer.esteActiv ? 'Disponibil' : 'Arhivat'}
            </span></td>
            <td><div className="ops-actions">
              <button type="button" className="btn-secondary ops-button" disabled={pending} onClick={() => edit(offer)}>
                <Pencil size={15} aria-hidden="true" /> Editează
              </button>
              <button type="button" className={offer.esteActiv ? 'btn-danger-sm ops-button' : 'btn-secondary ops-button'} disabled={pending}
                onClick={() => setAvailability(offer.id, !offer.esteActiv)}>
                {offer.esteActiv ? <Archive size={15} aria-hidden="true" /> : <RotateCcw size={15} aria-hidden="true" />}
                {offer.esteActiv ? 'Arhivează' : 'Activează'}
              </button>
            </div></td>
          </tr>)}
        </OperationsTable>}
    </OperationsSection>
  </div>
}
