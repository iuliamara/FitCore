import { useEffect, useState } from 'react'
import api from '../../api'

const attempts = 15
const intervalMs = 2000

export function useCheckoutVerification(enabled, returned, reload, revision) {
  const [verification, setVerification] = useState({ state: 'CHECKING', delayed: false })

  useEffect(() => {
    if (!enabled) return
    const request = new AbortController()
    let timer
    let count = 0
    const check = async () => {
      count += 1
      try {
        const { data } = await api.get('/abonamente/checkout/status', { signal: request.signal, timeout: 4000 })
        if (request.signal.aborted) return
        const pending = data.state === 'PENDING' || (returned && ['OPEN', 'CREATING'].includes(data.state))
        setVerification({ ...data, delayed: pending && count >= attempts })
        if (data.state === 'FULFILLED') {
          await reload()
          return
        }
        if (!pending) return
      } catch {
        if (request.signal.aborted) return
        if (count >= attempts) setVerification(previous => ({ ...previous, delayed: true }))
      }
      if (count < attempts) timer = setTimeout(check, intervalMs)
    }
    // Let Strict Mode discard the first setup without starting a request.
    Promise.resolve().then(() => { if (!request.signal.aborted) check() })
    return () => {
      request.abort()
      clearTimeout(timer)
    }
  }, [enabled, returned, reload, revision])

  return [verification, setVerification]
}
