import { useEffect } from 'react'
import { useAuth } from '../auth/useAuth'

const connections = new Map()
const eventNames = ['catalogue-changed', 'membership-changed', 'classes-changed', 'coaching-changed', 'plan-changed', 'admin-changed']

function subscribe(identity, refresh, events) {
  let connection = connections.get(identity)
  if (!connection) {
    const subscribers = new Set()
    // Keep the catalogue endpoint and its role contract; trainers use the same observer via /events.
    const url = identity.startsWith('ANTRENOR:') ? '/api/events' : '/api/abonamente/tipuri/events'
    const stream = typeof EventSource === 'function' ? new EventSource(url) : null
    const dispatch = event => {
      for (const subscriber of subscribers) {
        if (event.type === 'open' || subscriber.events.has(event.type)) subscriber.refresh()
      }
    }
    // Native EventSource reconnects. Every open reconciles changes missed while offline.
    const refreshVisible = () => {
      if (document.visibilityState === 'visible') dispatch({ type: 'open' })
    }
    for (const name of ['open', ...eventNames]) stream?.addEventListener(name, dispatch)
    window.addEventListener('focus', refreshVisible)
    document.addEventListener('visibilitychange', refreshVisible)
    connection = { subscribers, close() {
      for (const name of ['open', ...eventNames]) stream?.removeEventListener(name, dispatch)
      stream?.close()
      window.removeEventListener('focus', refreshVisible)
      document.removeEventListener('visibilitychange', refreshVisible)
    } }
    connections.set(identity, connection)
  }
  const subscriber = { refresh, events: new Set(events.split(' ')) }
  connection.subscribers.add(subscriber)
  return () => {
    connection.subscribers.delete(subscriber)
    if (connection.subscribers.size === 0) {
      connection.close()
      connections.delete(identity)
    }
  }
}

// Resource loaders still own cancellation, stale-response protection and refresh coalescing.
export function useResourceEvents(refresh, events) {
  const { account, authenticated, pending } = useAuth()
  const identity = authenticated && !pending && account ? `${account.rol}:${account.id}` : null
  useEffect(() => {
    if (identity) return subscribe(identity, refresh, events)
  }, [identity, refresh, events])
}
