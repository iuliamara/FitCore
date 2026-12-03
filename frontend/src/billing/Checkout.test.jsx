import { act, cleanup, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { MemoryRouter } from 'react-router'
import App from '../App'
import { accounts, deferred, mockApi, reply } from '../test/mockApi'
import { openHostedCheckout } from './checkoutNavigation'
vi.mock('./checkoutNavigation', () => ({ openHostedCheckout: vi.fn() }))
const id = '11111111-1111-4111-8111-111111111111'
const url = 'https://checkout.stripe.com/c/pay/cs_test_fixture'
const mount = path => render(<MemoryRouter initialEntries={[path]}><App /></MemoryRouter>)
describe('Stripe purchase UI with real provider and router', () => {
  let server, catalog
  beforeEach(() => {
    server = mockApi(accounts.CLIENT)
    catalog = { enabled: true, sandbox: true, offers: [{ offerId: 1, ready: true, interval: 'day', intervalCount: 30 }], pending: null }
    server.on('GET', '/billing/catalog', config => reply(config, catalog))
  })
  afterEach(() => { cleanup(); server.restore() })
  it('shows exact recurring terms and sandbox-only hosted purchase', async () => {
    mount('/member/membership')
    expect(await screen.findByText('Recurent: la fiecare 30 zile.')).toBeVisible()
    expect(screen.getByText(/Stripe sandbox: abonament recurent/)).toBeVisible()
    expect(screen.getByText('100,00 RON')).toBeVisible()
    expect(screen.getByRole('button', { name: 'Continuă în Stripe Checkout — test' })).toBeVisible()
    expect(screen.queryByRole('button', { name: 'Simulează activarea' })).not.toBeInTheDocument()
  })
  it('sends only local offer selection and uses the navigation boundary', async () => {
    server.on('POST', '/billing/checkout', config => reply(config, { attemptId: id, state: 'OPEN', checkoutUrl: url }))
    mount('/member/membership')
    await userEvent.click(await screen.findByRole('button', { name: 'Continuă în Stripe Checkout — test' }))
    await waitFor(() => expect(openHostedCheckout).toHaveBeenCalledWith(url))
    expect(server.requests.find(request => request.path === '/billing/checkout').body).toEqual({ offerId: 1 })
  })
  it('prevents duplicate clicks while checkout is being prepared', async () => {
    const pending = deferred()
    server.on('POST', '/billing/checkout', async config => reply(config, await pending.promise))
    mount('/member/membership')
    const button = await screen.findByRole('button', { name: 'Continuă în Stripe Checkout — test' })
    await userEvent.dblClick(button)
    expect(button).toBeDisabled()
    expect(server.requests.filter(request => request.path === '/billing/checkout')).toHaveLength(1)
    await act(async () => pending.resolve({ attemptId: id, state: 'OPEN', checkoutUrl: url }))
  })
  it('shows checkout errors without losing identity or retrying creation', async () => {
    server.on('POST', '/billing/checkout', config => reply(config, { error: 'STRIPE_UNAVAILABLE' }, 503))
    mount('/member/membership')
    await userEvent.click(await screen.findByRole('button', { name: 'Continuă în Stripe Checkout — test' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Checkout nu a putut fi deschis')
    expect(screen.getByLabelText('Contul curent')).toHaveTextContent(accounts.CLIENT.nume)
    expect(server.requests.filter(request => request.path === '/billing/checkout')).toHaveLength(1)
  })
  it('marks unmapped offers unavailable', async () => {
    catalog.offers[0].ready = false; mount('/member/membership')
    expect(await screen.findByText('Oferta nu este configurată pentru Stripe Checkout.')).toBeVisible()
    expect(screen.queryByRole('button', { name: 'Continuă în Stripe Checkout — test' })).not.toBeInTheDocument()
  })
  it('preserves local demo actions only when Stripe is disabled', async () => {
    catalog.enabled = false; mount('/member/membership')
    expect(await screen.findByRole('button', { name: 'Simulează activarea' })).toBeVisible()
    expect(screen.queryByRole('button', { name: 'Continuă în Stripe Checkout — test' })).not.toBeInTheDocument()
  })
  it('offers the pending attempt rather than a second purchase', async () => {
    catalog.pending = { attemptId: id, state: 'OPEN' }; mount('/member/membership')
    expect(await screen.findByRole('link', { name: 'Status achiziție în curs' })).toHaveAttribute('href', '/member/checkout?attempt=' + id)
    expect(screen.getByRole('button', { name: 'Continuă în Stripe Checkout — test' })).toBeDisabled()
  })
  it.each([
    ['CREATING', 'Checkout este în pregătire.'],
    ['OPEN', 'Plata este în așteptare. Poți continua sesiunea existentă.'],
    ['CONFIRMING', 'Plata și activarea abonamentului sunt în curs de verificare.'],
    ['PAYMENT_FAILED', 'Plata nu a reușit. Poți reîncerca în aceeași sesiune Checkout.'],
    ['EXPIRED', 'Sesiunea Checkout a expirat. Nu a fost acordat acces.'],
    ['RECONCILIATION_REQUIRED', 'Plata necesită verificare manuală. Nu începe o altă achiziție.'],
  ])('renders %s without granting access or polling', async (state, message) => {
    server.on('GET', '/billing/attempts/' + id, config => reply(config, { attemptId: id, state }))
    mount('/member/checkout?attempt=' + id)
    expect(await screen.findByText(message)).toBeVisible()
    expect(server.requests.filter(request => request.path === '/billing/attempts/' + id)).toHaveLength(1)
    expect(server.requests.filter(request => request.method === 'POST')).toHaveLength(0)
  })
  it('does not interpret canceled navigation as proof of payment failure', async () => {
    server.on('GET', '/billing/attempts/' + id, config => reply(config, { attemptId: id, state: 'CONFIRMING' }))
    mount('/member/checkout?attempt=' + id + '&result=cancel')
    expect(await screen.findByText(/Revenirea nu confirmă anularea plății/)).toBeVisible()
  })
  it('refreshes current membership only after server-confirmed completion', async () => {
    server.on('GET', '/billing/attempts/' + id, config => reply(config, { attemptId: id, state: 'CONFIRMING' }))
    server.on('POST', '/billing/attempts/' + id + '/refresh', config => reply(config, { attemptId: id, state: 'COMPLETED', membershipId: 101 }))
    mount('/member/checkout?attempt=' + id)
    await userEvent.click(await screen.findByRole('button', { name: 'Verifică plata' }))
    expect(await screen.findByText('Plată sandbox confirmată. Abonamentul a fost activat.')).toBeVisible()
    expect(await screen.findByRole('heading', { name: 'Abonamentul meu' })).toBeVisible()
    expect(server.requests.some(request => request.path === '/abonamente/client/3/activ')).toBe(true)
  })
  it('shows network failures and allows explicit retry', async () => {
    server.on('GET', '/billing/attempts/' + id, () => { throw new Error('Controlled offline') })
    mount('/member/checkout?attempt=' + id)
    expect(await screen.findByRole('alert')).toHaveTextContent('Datele nu au putut fi încărcate')
    server.on('GET', '/billing/attempts/' + id, config => reply(config, { state: 'OPEN' }))
    await userEvent.click(screen.getByRole('button', { name: 'Reîncearcă' }))
    expect(await screen.findByText(/Plata este în așteptare/)).toBeVisible()
  })
  it('does not expose another account attempt after ownership denial', async () => {
    server.on('GET', '/billing/attempts/' + id, config => reply(config, { error: 'ACCESS_DENIED' }, 403))
    mount('/member/checkout?attempt=' + id)
    expect((await screen.findAllByText('Nu ai permisiunea necesară pentru această acțiune.')).length).toBeGreaterThan(0)
    expect(screen.queryByRole('button', { name: 'Verifică plata' })).not.toBeInTheDocument()
    expect(screen.getByLabelText('Contul curent')).toHaveTextContent(accounts.CLIENT.nume)
  })
  it('cancels the status read when leaving the page', async () => {
    const pending = deferred(); let signal
    server.on('GET', '/billing/attempts/' + id, async config => { signal = config.signal; return reply(config, await pending.promise) })
    const mounted = mount('/member/checkout?attempt=' + id)
    await waitFor(() => expect(signal).toBeDefined()); mounted.unmount()
    expect(signal.aborted).toBe(true)
    await act(async () => pending.resolve({ state: 'COMPLETED' }))
  })
  it('admin verifies mapping with controlled term fields', async () => {
    server.setAccount(accounts.ADMIN); Object.assign(catalog.offers[0], { ready: false, productId: 'prod_fixture', priceId: 'price_fixture', verifiedAt: 1800000000000 })
    server.on('POST', '/billing/offers/1/mapping', config => { catalog.offers[0].ready = true; return reply(config, { verified: true }) })
    mount('/admin/subscriptions')
    expect(await screen.findByText(/Asociere existentă — necesită reverificare/)).toBeVisible()
    expect(screen.getByText(/Product: prod_fixture; Price: price_fixture/)).toBeVisible()
    expect(screen.getByText(/Ultima verificare:/)).toHaveTextContent('UTC')
    await userEvent.type(screen.getByLabelText('ID ofertă'), '1')
    await userEvent.type(screen.getByLabelText('Stripe Product ID'), 'prod_fixture')
    await userEvent.type(screen.getByLabelText('Stripe Price ID'), 'price_fixture')
    await userEvent.click(screen.getByRole('button', { name: 'Verifică asocierea' }))
    expect(await screen.findByText('Asocierea a fost verificată în Stripe sandbox.')).toBeVisible()
    expect(server.requests.find(request => request.path === '/billing/offers/1/mapping').body)
      .toEqual({ productId: 'prod_fixture', priceId: 'price_fixture', interval: 'day', intervalCount: 30 })
  })
  it('admin mapping errors are visible', async () => {
    server.setAccount(accounts.ADMIN)
    server.on('POST', '/billing/offers/1/mapping', config => reply(config, { error: 'PRICE_MISMATCH' }, 409))
    mount('/admin/subscriptions')
    await userEvent.type(await screen.findByLabelText('ID ofertă'), '1')
    await userEvent.type(screen.getByLabelText('Stripe Product ID'), 'prod_fixture')
    await userEvent.type(screen.getByLabelText('Stripe Price ID'), 'price_fixture')
    await userEvent.click(screen.getByRole('button', { name: 'Verifică asocierea' }))
    expect(await screen.findByText(/Asocierea nu corespunde ofertei/)).toBeVisible()
  })
})
