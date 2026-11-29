import { useCallback, useState } from 'react'

export function useFeedback() {
  const [feedback, setFeedback] = useState(null)
  const showError = useCallback(text => setFeedback({ tone: 'error', text }), [])
  const showSuccess = useCallback(text => setFeedback({ tone: 'success', text }), [])
  const clearFeedback = useCallback(() => setFeedback(null), [])
  return { feedback, showError, showSuccess, clearFeedback }
}
