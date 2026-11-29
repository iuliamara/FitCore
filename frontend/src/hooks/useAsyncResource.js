import { useCallback, useEffect, useRef, useState } from 'react'
import { isCancel } from 'axios'

// A loader is memoized by its caller. No cache or account state lives in this hook.
export function useAsyncResource(loader, initialData) {
  const [state, setState] = useState({ data: initialData, loading: true, error: null })
  const mounted = useRef(false)
  const sequence = useRef(0)
  const controller = useRef(null)
  const reload = useCallback(async () => {
    const ticket = ++sequence.current
    controller.current?.abort()
    const request = new AbortController()
    controller.current = request
    setState(previous => ({ ...previous, loading: true, error: null }))
    try {
      const data = await loader(request.signal)
      if (mounted.current && ticket === sequence.current) setState({ data, loading: false, error: null })
      return data
    } catch (error) {
      if (!isCancel(error) && mounted.current && ticket === sequence.current) {
        setState(previous => ({ ...previous, loading: false, error }))
      }
      return undefined
    }
  }, [loader])

  const cancelPending = useCallback(() => {
    mounted.current = false; sequence.current++; controller.current?.abort()
  }, [])
  useEffect(() => {
    mounted.current = true
    // Begin external I/O in a microtask; cleanup also covers StrictMode's discarded setup.
    Promise.resolve().then(() => { if (mounted.current) reload() })
    return cancelPending
  }, [reload, cancelPending])

  const updateData = useCallback(update => {
    if (mounted.current) setState(previous => ({ ...previous, data: typeof update === 'function' ? update(previous.data) : update }))
  }, [])
  return { ...state, reload, updateData }
}
