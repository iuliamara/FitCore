import { act, cleanup, render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import App from '../App'
import * as navigation from '../utils/checkout'
import { accounts, deferred, mockApi, reply } from '../test/mockApi'

const target = 'https://checkout.stripe.com/g/pay/cs_test_fixture#token'
const offer = { id: 21, denumire: 'FitCore fixture', pretBani: 1999, moneda: 'RON', durataZile: 30,
  beneficii: '', entitlements: ['GYM_ACCESS'], disponibil: true, checkoutAvailable: true }

describe('hosted membership Checkout', () => {
  let server
  beforeEach(() => {
    server = mockApi(accounts.CLIENT)
    server.on('GET', '/abonamente/checkout/status', config => reply(config, { state: 'NONE' }))
    server.on('GET', '/abonamente/tipuri', config => reply(config, [offer, {
      ...offer, id: 22, denumire: 'Local only', checkoutAvailable: undefined,
    }]))
  })
  afterEach(() => { cleanup(); server.restore(); vi.unstubAllGlobals() })

  const mount = (query = '') => render(<MemoryRouter initialEntries={['/member/membership' + query]}><App /></MemoryRouter>)
  const starts = () => server.requests.filter(request => request.method === 'POST' && request.path === '/abonamente/checkout')
  const catalogueReads = () => server.requests.filter(request => request.method === 'GET' && request.path === '/abonamente/tipuri')

  function mockCatalogueStream() {
    const stream = Object.assign(new EventTarget(), { close: vi.fn() })
    const eventSource = vi.fn(function () { return stream })
    vi.stubGlobal('EventSource', eventSource)
    return { stream, eventSource }
  }

  it('refreshes current membership and paid history from an owner membership event', async () => {
    const { stream } = mockCatalogueStream()
    const plan = { ...offer, denumire: 'Purchased sandbox plan' }
    const initial = { id: 55, tip: plan, sursa: 'STRIPE', termeni: 'CAPTURED', validitate: 'EXPIRED',
      dataActivare: '2031-04-04T12:00:00Z', dataExpirare: '2031-05-04T12:00:00Z' }
    const renewal = { ...initial, id: 56, validitate: 'ACTIVE',
      dataActivare: initial.dataExpirare, dataExpirare: '2031-06-03T12:00:00Z' }
    let renewed = false
    server.on('GET', '/abonamente/client/3/activ', config =>
      renewed ? reply(config, renewal) : reply(config, null, 204))
    server.on('GET', '/abonamente/client/3/istoric', config => reply(config, renewed ? [renewal, initial] : [initial]))
    mount()
    expect(await screen.findByText('Nu ai un abonament activ.')).toBeVisible()
    renewed = true
    await act(async () => stream.dispatchEvent(new Event('membership-changed')))
    expect(await screen.findByRole('heading', { name: plan.denumire })).toBeVisible()
    expect(within(screen.getByRole('region', { name: 'Istoric abonamente' })).getAllByText(plan.denumire)).toHaveLength(2)
    expect(starts()).toHaveLength(0)
  })

  it('clears selection on changed terms or lost availability and requires the member to select again', async () => {
    let catalogue = [{ ...offer, entitlements: ['GYM_ACCESS', 'GROUP_CLASS_BOOKING'] }]
    server.on('GET', '/abonamente/tipuri', config => reply(config, catalogue))
    mount()
    const radio = () => screen.getByRole('radio', { name: /FitCore fixture/ })
    await userEvent.click(await screen.findByRole('radio', { name: /FitCore fixture/ }))
    expect(radio()).toBeChecked()
    const focus = () => act(async () => window.dispatchEvent(new Event('focus')))

    catalogue = [{ ...catalogue[0], entitlements: ['GROUP_CLASS_BOOKING', 'GYM_ACCESS'] }]
    await focus()
    expect(radio()).toBeChecked()

    catalogue = [{ ...catalogue[0], pretBani: 2499 }]
    await focus()
    expect(screen.getByText(/^24,99 RON la fiecare/)).toBeVisible()
    expect(radio()).not.toBeChecked()
    expect(screen.queryByRole('button', { name: 'Plătește acum' })).not.toBeInTheDocument()

    await userEvent.click(radio())
    catalogue = [{ ...catalogue[0], checkoutAvailable: false }]
    await focus()
    expect(screen.queryByRole('radio', { name: /FitCore fixture/ })).not.toBeInTheDocument()
    catalogue = [{ ...catalogue[0], checkoutAvailable: true }]
    await focus()
    expect(radio()).not.toBeChecked()
    expect(starts()).toHaveLength(0)
  })

  it('coalesces catalogue events, reconciles after reconnect and closes the stream on navigation', async () => {
    const { stream, eventSource } = mockCatalogueStream()
    const first = deferred()
    mount()
    await screen.findByRole('radio', { name: /FitCore fixture/ })
    expect(eventSource).toHaveBeenCalledWith('/api/abonamente/tipuri/events')
    let updateReads = 0
    server.on('GET', '/abonamente/tipuri', async config => {
      if (++updateReads === 1) {
        await first.promise
        return reply(config, [offer])
      }
      return reply(config, [{ ...offer, durataZile: 45 }])
    })
    await act(async () => {
      stream.dispatchEvent(new Event('catalogue-changed'))
      stream.dispatchEvent(new Event('catalogue-changed'))
      stream.dispatchEvent(new Event('catalogue-changed'))
    })
    expect(catalogueReads()).toHaveLength(2)
    await act(async () => first.resolve())
    expect(screen.getByText(/^19,99 RON la fiecare 45/)).toBeVisible()
    expect(catalogueReads()).toHaveLength(3)

    server.on('GET', '/abonamente/tipuri', config => reply(config, [{ ...offer, durataZile: 60 }]))
    await act(async () => stream.dispatchEvent(new Event('open')))
    expect(screen.getByText(/^19,99 RON la fiecare 60/)).toBeVisible()

    const outstanding = deferred()
    server.on('GET', '/abonamente/tipuri', async config => {
      await outstanding.promise
      return reply(config, [offer])
    })
    await act(async () => stream.dispatchEvent(new Event('catalogue-changed')))
    const request = catalogueReads().at(-1)
    await userEvent.click(screen.getByRole('link', { name: 'Profilul meu' }))
    expect(stream.close).toHaveBeenCalled()
    expect(request.config.signal.aborted).toBe(true)
    await act(async () => { outstanding.resolve(); stream.dispatchEvent(new Event('catalogue-changed')) })
    expect(catalogueReads()).toHaveLength(5)

    await userEvent.click(screen.getByRole('link', { name: 'Abonament' }))
    expect(await screen.findByText(/^19,99 RON la fiecare 30/)).toBeVisible()
    expect(catalogueReads()).toHaveLength(6)
  })

  it('refreshes the administrator catalogue when another client changes it', async () => {
    const { stream } = mockCatalogueStream()
    server.setAccount(accounts.ADMIN)
    render(<MemoryRouter initialEntries={['/admin/subscriptions']}><App /></MemoryRouter>)
    await screen.findByRole('cell', { name: 'FitCore fixture' })
    server.on('GET', '/abonamente/tipuri', config => reply(config, [{ ...offer, denumire: 'Edited remotely' }]))
    await act(async () => stream.dispatchEvent(new Event('catalogue-changed')))
    expect(screen.getByRole('cell', { name: 'Edited remotely' })).toBeVisible()
  })

  it('only offers paid selection for mapped plans and redirects after a single request', async () => {
    const response = deferred()
    const redirect = vi.spyOn(navigation, 'redirectToCheckout').mockImplementation(() => {})
    server.on('POST', '/abonamente/checkout', async config => {
      await response.promise
      return reply(config, { url: target })
    })
    mount()
    expect(await screen.findByText('19,99 RON la fiecare 30 de zile. Abonamentul se reînnoiește automat.')).toBeVisible()
    expect(screen.queryByRole('radio', { name: /Local only/ })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Plătește acum' })).not.toBeInTheDocument()
    await userEvent.click(screen.getByRole('radio', { name: 'Selectează FitCore fixture' }))
    expect(starts()).toHaveLength(0)
    const card = screen.getByRole('heading', { name: 'FitCore fixture' }).closest('.plan-card')
    const pay = within(card).getByRole('button', { name: 'Plătește acum' })
    await userEvent.dblClick(pay)
    expect(pay).toBeDisabled()
    expect(starts().map(request => request.body)).toEqual([{ tipId: 21 }])
    await act(async () => response.resolve())
    expect(redirect).toHaveBeenCalledExactlyOnceWith(target)
  })

  it('shows a provider failure and releases the payment button', async () => {
    const redirect = vi.spyOn(navigation, 'redirectToCheckout').mockImplementation(() => {})
    server.on('POST', '/abonamente/checkout', config => reply(config, { error: 'CHECKOUT_PROVIDER_FAILED' }, 502))
    mount()
    await userEvent.click(await screen.findByRole('radio', { name: 'Selectează FitCore fixture' }))
    const pay = screen.getByRole('button', { name: 'Plătește acum' })
    await userEvent.click(pay)
    expect(await screen.findByRole('alert')).toHaveTextContent('Stripe nu a putut procesa cererea')
    expect(pay).toBeEnabled()
    expect(redirect).not.toHaveBeenCalled()
  })

  it('shows pending verification on return without claiming payment or writing membership state', async () => {
    server.on('GET', '/abonamente/checkout/status', config => reply(config, { state: 'OPEN' }))
    mount('?checkout=returned')
    expect(await screen.findByText(/Plata trebuie verificată/)).toBeVisible()
    expect(screen.getByText('Nu ai un abonament activ.')).toBeVisible()
    expect(server.requests.some(request => request.method === 'POST')).toBe(false)
  })

  it('polls pending Checkout and refreshes the purchased membership once the backend confirms it', async () => {
    let confirmed = false
    let checks = 0
    server.on('GET', '/abonamente/checkout/status', config => {
      confirmed = ++checks > 1
      return reply(config, confirmed ? { state: 'FULFILLED', membershipId: 55 } : { state: 'PENDING' })
    })
    server.on('GET', '/abonamente/client/3/activ', config => confirmed
      ? reply(config, { id: 55, tip: { ...offer, denumire: 'Purchased sandbox plan' }, sursa: 'STRIPE',
        termeni: 'CAPTURED', dataActivare: '2031-04-04T12:00:00Z', dataExpirare: '2031-05-04T12:00:00Z' })
      : reply(config, null, 204))
    mount('?checkout=returned')
    expect(await screen.findByText(/Plata trebuie verificată/)).toBeVisible()
    expect(screen.getByRole('radio', { name: /FitCore fixture/ })).toBeDisabled()
    expect(await screen.findByRole('heading', { name: 'Purchased sandbox plan' }, { timeout: 5000 })).toBeVisible()
    expect(screen.getByText(/Plata a fost verificată/)).toBeVisible()
    expect(checks).toBe(2)
    expect(starts()).toHaveLength(0)
  })

  it('leaves cancellation to an explicit authenticated request', async () => {
    server.on('POST', '/abonamente/checkout/cancel', config => reply(config, null, 204))
    mount('?checkout=canceled')
    expect(await screen.findByText(/Poți relua plata sau închide sesiunea Stripe/)).toBeVisible()
    expect(server.requests.some(request => request.method === 'POST')).toBe(false)
    await userEvent.click(screen.getByRole('button', { name: 'Închide sesiunea Checkout' }))
    expect(await screen.findByText('Sesiunea Checkout a fost închisă.')).toBeVisible()
    expect(server.requests.filter(request => request.method === 'POST').map(request => request.path)).toEqual(['/abonamente/checkout/cancel'])
  })

  it('confirms subscription cancellation, prevents duplicates and keeps the paid plan visible', async () => {
    const request = deferred()
    const expiration = '2031-05-04T12:00:00Z'
    const confirmed = { state: 'FULFILLED', membershipId: 55, subscription: { canCancel: false, scheduledAt: expiration } }
    server.on('GET', '/abonamente/checkout/status', config =>
      reply(config, { ...confirmed, subscription: { canCancel: true } }))
    server.on('GET', '/abonamente/client/3/activ', config => reply(config, { id: 55,
      tip: { ...offer, denumire: 'Purchased sandbox plan' }, sursa: 'STRIPE', termeni: 'CAPTURED',
      dataActivare: '2031-04-04T12:00:00Z', dataExpirare: expiration }))
    server.on('POST', '/abonamente/subscription/cancel', async config => {
      await request.promise
      return reply(config, confirmed)
    })
    const confirm = vi.fn().mockReturnValueOnce(false).mockReturnValue(true)
    vi.stubGlobal('confirm', confirm)
    mount()
    const cancel = await screen.findByRole('button', { name: 'Anulează reînnoirea automată' })
    await userEvent.click(cancel)
    expect(server.requests.filter(request => request.method === 'POST')).toHaveLength(0)
    await userEvent.dblClick(cancel)
    expect(cancel).toBeDisabled()
    expect(server.requests.filter(request => request.method === 'POST').map(request => request.path))
      .toEqual(['/abonamente/subscription/cancel'])
    expect(server.requests.find(request => request.method === 'POST').body).toEqual({ membershipId: 55 })
    expect(confirm).toHaveBeenCalledTimes(2)
    expect(screen.queryByText(/Anulare programată/)).not.toBeInTheDocument()
    await act(async () => request.resolve())
    expect(await screen.findByText(/Anulare programată pentru/)).toBeVisible()
    expect(screen.getByRole('heading', { name: 'Purchased sandbox plan' })).toBeVisible()
    expect(screen.getByRole('radio', { name: /FitCore fixture/ })).toBeDisabled()
    expect(screen.queryByRole('button', { name: 'Anulează reînnoirea automată' })).not.toBeInTheDocument()
  })

  it('allows a retry after the provider fails to confirm subscription cancellation', async () => {
    const status = { state: 'FULFILLED', membershipId: 55, subscription: { canCancel: true } }
    server.on('GET', '/abonamente/checkout/status', config => reply(config, status))
    let attempts = 0
    server.on('POST', '/abonamente/subscription/cancel', config => ++attempts === 1
      ? reply(config, { error: 'STRIPE_CANCELLATION_FAILED' }, 502)
      : reply(config, { ...status, subscription: { canCancel: false, scheduledAt: '2031-05-04T12:00:00Z' } }))
    vi.stubGlobal('confirm', vi.fn(() => true))
    mount()
    const cancel = await screen.findByRole('button', { name: 'Anulează reînnoirea automată' })
    await userEvent.click(cancel)
    expect(await screen.findByRole('alert')).toHaveTextContent('Stripe nu a confirmat anularea')
    expect(cancel).toBeEnabled()
    await userEvent.click(cancel)
    expect(await screen.findByText(/Anulare programată pentru/)).toBeVisible()
    expect(attempts).toBe(2)
  })

  it.each([
    'https://checkout.stripe.com.example.test/g/pay/cs_test_fixture',
    'https://checkout.stripe.com@example.test/c/pay/cs_test_fixture',
    'https://@checkout.stripe.com/g/pay/cs_test_fixture',
    'http://checkout.stripe.com/g/pay/cs_test_fixture',
    'https://checkout.stripe.com:444/g/pay/cs_test_fixture',
    'https://checkout.stripe.com/g/pay/cs_test_fixture/extra',
    'https://checkout.stripe.com/g/pay/cs_test_fixture#opaque\rstate',
  ])('rejects an invalid redirect destination (%s)', invalidTarget => {
    expect(() => navigation.redirectToCheckout(invalidTarget)).toThrow('Invalid Stripe Checkout URL')
  })

  it.each([
    'https://checkout.stripe.com/g/pay/cs_test_fixture#opaque%2F|"state"',
    'https://checkout.stripe.com:443/c/pay/cs_test_fixture#opaque%2F|"state"',
  ])('navigates with the original Stripe URL and opaque fragment (%s)', hostedTarget => {
    const assign = vi.fn()
    vi.stubGlobal('window', { location: { assign } })
    try {
      navigation.redirectToCheckout(hostedTarget)
      expect(assign).toHaveBeenCalledExactlyOnceWith(hostedTarget)
    } finally {
      vi.unstubAllGlobals()
    }
  })
})
