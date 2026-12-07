import { useEffect } from 'react'

export function useCatalogueEvents(refresh) {
  useEffect(() => {
    const stream = typeof EventSource === 'function' ? new EventSource('/api/abonamente/tipuri/events') : null
    // Opening again after a disconnect also reconciles changes missed while offline.
    stream?.addEventListener('open', refresh)
    stream?.addEventListener('catalogue-changed', refresh)
    stream?.addEventListener('membership-changed', refresh)
    const refreshVisible = () => {
      if (document.visibilityState === 'visible') refresh()
    }
    window.addEventListener('focus', refreshVisible)
    document.addEventListener('visibilitychange', refreshVisible)
    return () => {
      stream?.removeEventListener('open', refresh)
      stream?.removeEventListener('catalogue-changed', refresh)
      stream?.removeEventListener('membership-changed', refresh)
      stream?.close()
      window.removeEventListener('focus', refreshVisible)
      document.removeEventListener('visibilitychange', refreshVisible)
    }
  }, [refresh])
}
