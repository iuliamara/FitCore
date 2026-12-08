import { Link } from 'react-router'
import { businessErrorMessage } from '../../../api'
import { ErrorState } from '../feedback/Feedback'

const restrictions = new Set([
  'MEMBERSHIP_REQUIRED', 'MEMBERSHIP_EXPIRED', 'MEMBERSHIP_NOT_STARTED', 'MEMBERSHIP_ENDED', 'ENTITLEMENT_REQUIRED',
])

function isMembershipRestriction(error) {
  return restrictions.has(error?.response?.data?.error)
}

function MembershipLink() {
  return <Link className="btn-secondary member-action" to="/member/membership">Mergi la abonament</Link>
}

export function MemberErrorState({ error, onRetry }) {
  const restricted = isMembershipRestriction(error)
  return <ErrorState error={error} onRetry={restricted ? undefined : onRetry}
    action={restricted ? <MembershipLink /> : undefined} />
}

export function MemberActionError({ error, fallback }) {
  return <span className="member-feedback-actions">
    {businessErrorMessage(error, fallback)}
    {isMembershipRestriction(error) && <MembershipLink />}
  </span>
}
