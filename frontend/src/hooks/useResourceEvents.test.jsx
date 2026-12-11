import { StrictMode } from 'react'
import { act, cleanup, render } from '@testing-library/react'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { AuthContext } from '../auth/AuthContext'
import { accounts } from '../test/mockApi'
import { useResourceEvents } from './useResourceEvents'
import { useCatalogueEvents } from './useCatalogueEvents'

let streams, eventSource
beforeEach(() => {
  streams = []
  eventSource = vi.fn(function () {
    const stream = Object.assign(new EventTarget(), { close: vi.fn() })
    streams.push(stream)
    return stream
  })
  vi.stubGlobal('EventSource', eventSource)
})
afterEach(() => { cleanup(); vi.unstubAllGlobals() })

function Consumer({ refresh, events }) {
  useResourceEvents(refresh, events)
  return null
}
function Catalogue({ refresh }) { useCatalogueEvents(refresh); return null }
function Session({ account = accounts.CLIENT, pending = null, children }) {
  return <AuthContext.Provider value={{ account, pending, authenticated: !!account }}>{children}</AuthContext.Provider>
}

it('shares one stream across catalogue and resource subscribers and filters invalidations', () => {
  const classes = vi.fn(), catalogue = vi.fn(), coaching = vi.fn()
  const view = render(<Session>
    <Catalogue key="catalogue" refresh={catalogue} />
    <Consumer key="classes" refresh={classes} events="classes-changed" />
    <Consumer key="coaching" refresh={coaching} events="coaching-changed" />
  </Session>)
  expect(eventSource).toHaveBeenCalledExactlyOnceWith('/api/abonamente/tipuri/events')
  act(() => streams[0].dispatchEvent(new Event('classes-changed')))
  expect(classes).toHaveBeenCalledTimes(1)
  expect(catalogue).not.toHaveBeenCalled()
  expect(coaching).not.toHaveBeenCalled()
  act(() => streams[0].dispatchEvent(new Event('membership-changed')))
  expect(catalogue).toHaveBeenCalledTimes(1)
  act(() => streams[0].dispatchEvent(new Event('open')))
  expect(classes).toHaveBeenCalledTimes(2)
  expect(coaching).toHaveBeenCalledTimes(1)
  view.rerender(<Session><Consumer key="classes" refresh={classes} events="classes-changed" /></Session>)
  expect(streams[0].close).not.toHaveBeenCalled()
  act(() => window.dispatchEvent(new Event('focus')))
  expect(classes).toHaveBeenCalledTimes(3)
  expect(coaching).toHaveBeenCalledTimes(1)
  view.unmount()
  expect(streams[0].close).toHaveBeenCalledTimes(1)
  act(() => {
    streams[0].dispatchEvent(new Event('classes-changed'))
    window.dispatchEvent(new Event('focus'))
  })
  expect(classes).toHaveBeenCalledTimes(3)
})

it('releases connections and callbacks when logging out or switching identities', () => {
  const refresh = vi.fn()
  const view = render(<Session><Consumer refresh={refresh} events="plan-changed" /></Session>)
  view.rerender(<Session account={accounts.ANTRENOR}><Consumer refresh={refresh} events="plan-changed" /></Session>)
  expect(streams[0].close).toHaveBeenCalledTimes(1)
  expect(eventSource).toHaveBeenCalledTimes(2)
  expect(eventSource).toHaveBeenLastCalledWith('/api/events')
  act(() => streams[0].dispatchEvent(new Event('plan-changed')))
  expect(refresh).not.toHaveBeenCalled()
  act(() => streams[1].dispatchEvent(new Event('plan-changed')))
  expect(refresh).toHaveBeenCalledTimes(1)
  view.rerender(<Session account={accounts.ANTRENOR} pending="logout"><Consumer refresh={refresh} events="plan-changed" /></Session>)
  expect(streams[1].close).toHaveBeenCalledTimes(1)
  view.rerender(<Session account={null}><Consumer refresh={refresh} events="plan-changed" /></Session>)
  expect(eventSource).toHaveBeenCalledTimes(2)
})

it('keeps only one active connection through StrictMode setup and callback changes', () => {
  const initial = vi.fn(), updated = vi.fn()
  const content = refresh => <StrictMode><Session><Consumer refresh={refresh} events="coaching-changed" /></Session></StrictMode>
  const view = render(content(initial))
  expect(streams.filter(stream => !stream.close.mock.calls.length)).toHaveLength(1)
  view.rerender(content(updated))
  act(() => streams.forEach(stream => stream.dispatchEvent(new Event('coaching-changed'))))
  expect(initial).not.toHaveBeenCalled()
  expect(updated).toHaveBeenCalledTimes(1)
  view.unmount()
  expect(streams.every(stream => stream.close.mock.calls.length === 1)).toBe(true)
})
