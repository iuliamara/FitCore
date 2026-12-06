import { cleanup, render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it } from 'vitest'
import App from '../App'
import { accounts, mockApi, reply } from '../test/mockApi'

const className = 'Synthetic group class'
const bookingPath = '/rezervari/user/3'

function todayAtNoon() {
  const today = new Date()
  return new Date(Date.UTC(today.getFullYear(), today.getMonth(), today.getDate(), 12)).toISOString()
}

describe('class availability on the member routes', () => {
  let server, groupClass, bookings

  beforeEach(() => {
    server = mockApi(accounts.CLIENT)
    groupClass = { id: 21, tip: className, dataOra: todayAtNoon(), capacitateMaxima: 5, locuriDisponibile: 3 }
    bookings = []
    server.on('GET', '/clase', config => reply(config, [{ ...groupClass }]))
    server.on('GET', bookingPath, config => reply(config, bookings))
    server.on('POST', '/rezervari', (config, body) => {
      expect(body).toEqual({ clasaId: groupClass.id })
      groupClass.locuriDisponibile -= 1
      const booking = { id: 51, clasa: { ...groupClass }, status: 'activ' }
      bookings = [booking]
      return reply(config, booking)
    })
    server.on('DELETE', '/rezervari/51', config => {
      groupClass.locuriDisponibile += 1
      bookings = []
      return reply(config, null)
    })
  })

  afterEach(() => { cleanup(); server.restore() })

  const classRow = () => within(screen.getByRole('row', { name: new RegExp(className) }))

  async function openSchedule() {
    render(<MemoryRouter initialEntries={['/member/classes']}><App /></MemoryRouter>)
    await screen.findByText(className)
  }

  it('shows the server availability and reserved status after a successful reservation', async () => {
    await openSchedule()
    expect(classRow().getByRole('cell', { name: '3/5' })).toBeVisible()
    groupClass.locuriDisponibile = 2 // Another member booked after this page loaded.
    await userEvent.click(classRow().getByRole('button', { name: 'Rezervă' }))

    expect(await screen.findByRole('cell', { name: '1/5' })).toBeVisible()
    expect(classRow().getByRole('cell', { name: 'Rezervat', exact: true })).toBeVisible()
    expect(classRow().getByRole('button', { name: /Rezervat/ })).toBeDisabled()
  })

  it('marks a class full after the last place is booked and offers no further reservation', async () => {
    groupClass.locuriDisponibile = 1
    await openSchedule()
    await userEvent.click(classRow().getByRole('button', { name: 'Rezervă' }))

    expect(await screen.findByRole('cell', { name: '0/5' })).toBeVisible()
    expect(classRow().getByRole('cell', { name: 'Complet' })).toBeVisible()
    expect(classRow().getByRole('button', { name: /Rezervat/ })).toBeDisabled()
  })

  it('offers no reservation for an unbooked class with zero availability', async () => {
    groupClass.locuriDisponibile = 0
    await openSchedule()

    const fullButton = classRow().getByRole('button', { name: 'Complet' })
    expect(fullButton).toBeDisabled()
    await userEvent.click(fullButton)
    expect(server.requests.filter(request => request.method === 'POST' && request.path === '/rezervari')).toHaveLength(0)
  })

  it('preserves availability and enables retry when a reservation fails', async () => {
    server.on('POST', '/rezervari', config => reply(config, { error: 'MEMBERSHIP_REQUIRED' }, 422))
    await openSchedule()
    await userEvent.click(classRow().getByRole('button', { name: 'Rezervă' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Ai nevoie de un abonament')
    expect(classRow().getByRole('cell', { name: '3/5' })).toBeVisible()
    expect(classRow().getByRole('button', { name: 'Rezervă' })).toBeEnabled()
    expect(server.requests.filter(request => request.path === '/clase')).toHaveLength(1)
  })

  it.each([
    ['Rezervările mele', 'Nu ai rezervări viitoare.'],
    ['Tablou de bord', 'Nu ai rezervări active momentan.'],
  ])('restores availability after cancellation from %s and permits rebooking', async (page, emptyMessage) => {
    await openSchedule()
    await userEvent.click(classRow().getByRole('button', { name: 'Rezervă' }))
    expect(await screen.findByRole('cell', { name: '2/5' })).toBeVisible()

    await userEvent.click(screen.getByRole('link', { name: page }))
    await userEvent.click(await screen.findByRole('button', { name: 'Anulează' }))
    expect(await screen.findByText(emptyMessage)).toBeVisible()
    const deleteIndex = server.requests.findIndex(request => request.method === 'DELETE' && request.path === '/rezervari/51')
    expect(deleteIndex).toBeGreaterThanOrEqual(0)
    expect(server.requests.slice(deleteIndex + 1)).toEqual(expect.arrayContaining([
      expect.objectContaining({ method: 'GET', path: bookingPath }),
    ]))

    await userEvent.click(screen.getByRole('link', { name: 'Program clase' }))
    expect(await screen.findByRole('cell', { name: '3/5' })).toBeVisible()
    const reserve = classRow().getByRole('button', { name: 'Rezervă' })
    expect(reserve).toBeEnabled()
    await userEvent.click(reserve)
    expect(await screen.findByRole('cell', { name: '2/5' })).toBeVisible()
    expect(classRow().getByRole('button', { name: /Rezervat/ })).toBeDisabled()
  })
})
