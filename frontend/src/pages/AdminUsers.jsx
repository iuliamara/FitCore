import { UsersRound } from 'lucide-react'
import { useCallback, useState } from 'react'
import { OperationsHeader, OperationsSection, OperationsTable } from '../components/operations/OperationsUI'
import { LoadingState, EmptyState, ErrorState } from '../components/feedback/Feedback'
import { useAsyncResource } from '../hooks/useAsyncResource'
import { useResourceEvents } from '../hooks/useResourceEvents'
import { roleNames } from '../app/routing/navigation'
import { validityLabels } from '../utils/membership'
import api from '../../api'

export default function AdminUsers() {
  const [search, setSearch] = useState('')
  const [role, setRole] = useState('')
  const load = useCallback(async signal => (await api.get('/admin/users', { signal })).data, [])
  const { data: users, loading, error, reload, refresh } = useAsyncResource(load, [])
  useResourceEvents(refresh, 'admin-changed')
  const query = search.trim().toLocaleLowerCase('ro')
  const visible = users.filter(user => (!role || user.rol === role)
    && (!query || user.nume.toLocaleLowerCase('ro').includes(query) || user.email.toLocaleLowerCase('ro').includes(query)))

  return <div className="ops-page">
    <OperationsHeader icon={UsersRound} title="Management utilizatori" description="Consultă toate conturile, abonamentele membrilor și activitatea antrenorilor." />
    <OperationsSection id="admin-users-list" title="Conturi înregistrate">
      <div className="ops-form form-grid">
        <div className="form-group">
          <label htmlFor="admin-user-search">Caută după nume sau email</label>
          <input id="admin-user-search" type="search" value={search} onChange={event => setSearch(event.target.value)} />
        </div>
        <div className="form-group">
          <label htmlFor="admin-user-role">Rol</label>
          <select id="admin-user-role" value={role} onChange={event => setRole(event.target.value)}>
            <option value="">Toate rolurile</option>
            {Object.entries(roleNames).map(([value, name]) => <option value={value} key={value}>{name}</option>)}
          </select>
        </div>
      </div>
      {error ? <ErrorState error={error} onRetry={reload} /> : loading ? <LoadingState /> : <>
        <p className="ops-muted" aria-live="polite">{visible.length} din {users.length} conturi</p>
        {visible.length ? <OperationsTable label="Conturi înregistrate" columns={['Nume', 'Email', 'Rol', 'Abonament', 'Clienți activi', 'Cereri în așteptare']}>
          {visible.map(user => <tr key={user.id}>
            <td className="ops-cell-title">{user.nume}</td><td>{user.email}</td><td>{roleNames[user.rol] || user.rol}</td>
            <td>{user.rol === 'CLIENT' ? <>
              <span className={'badge ' + (user.membershipStatus === 'ACTIVE' ? 'badge-active' : 'badge-basic')}>
                {validityLabels[user.membershipStatus] || 'Fără abonament'}
              </span>{user.membershipType && <p className="ops-muted">{user.membershipType}</p>}
            </> : '—'}</td>
            <td className="ops-number">{user.activeClients ?? '—'}</td>
            <td className="ops-number">{user.pendingRequests ?? '—'}</td>
          </tr>)}
        </OperationsTable> : <EmptyState>{users.length ? 'Nu există conturi care corespund filtrelor.' : 'Nu există conturi înregistrate.'}</EmptyState>}
      </>}
    </OperationsSection>
  </div>
}
