import { Search, UsersRound } from 'lucide-react'
import { OperationsHeader, OperationsSection } from '../components/operations/OperationsUI'

export default function AdminUsers() {
  return <div className="ops-page">
    <OperationsHeader icon={UsersRound} title="Management utilizatori" description="Interfață demonstrativă pentru administrarea conturilor." />
    <OperationsSection id="admin-users-list" title="Conturi de clienți și antrenori">
      <div className="ops-form">
        <div className="form-group">
          <label htmlFor="admin-user-search">Caută utilizator</label>
          <input id="admin-user-search" type="search" disabled />
        </div>
        <div className="ops-actions">
          <button type="button" className="btn-secondary ops-button" disabled><Search size={16} aria-hidden="true" /> Caută</button>
        </div>
      </div>
      <p className="ops-muted">Căutarea, editarea și suspendarea conturilor sunt indisponibile în această demonstrație.</p>
    </OperationsSection>
  </div>
}
