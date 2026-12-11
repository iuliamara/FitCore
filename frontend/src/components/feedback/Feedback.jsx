import { LoaderCircle } from 'lucide-react'
import { businessErrorMessage } from '../../../api'

export function LoadingState({ children = 'Se încarcă...' }) {
  return <div className="empty-state loading-state" role="status" aria-live="polite">
    <LoaderCircle className="loading-icon" size={19} aria-hidden="true" />{children}
  </div>
}

export function EmptyState({ children }) {
  return <div className="empty-state">{children}</div>
}

export function InlineAlert({ children, tone = 'error', onDismiss }) {
  if (!children) return null
  return (
    <div className={`feedback feedback-${tone}`} role={tone === 'error' ? 'alert' : 'status'}>
      <span>{children}</span>
      {onDismiss && <button type="button" className="btn-link" onClick={onDismiss} aria-label="Închide mesajul">×</button>}
    </div>
  )
}

export function ErrorState({ error, message, onRetry, action }) {
  const text = message || businessErrorMessage(error, 'Datele nu au putut fi încărcate. Verifică conexiunea și reîncearcă.')
  return (
    <div className="feedback feedback-error" role="alert">
      <p>{text}</p>
      {action}
      {onRetry && <button type="button" className="btn-secondary" onClick={onRetry}>Reîncearcă</button>}
    </div>
  )
}
