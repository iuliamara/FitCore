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
  afterEach(() => { cleanup(); server.restore() })

  const mount = (query = '') => render(<MemoryRouter initialEntries={['/member/membership' + query]}><App /></MemoryRouter>)
  const starts = () => server.requests.filter(request => request.method === 'POST' && request.path === '/abonamente/checkout')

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
