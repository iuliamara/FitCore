import { LoadingState, EmptyState, ErrorState } from '../components/feedback/Feedback'
import { useCallback } from 'react'
import { useAuth } from '../auth/useAuth'
import { useAsyncResource } from '../hooks/useAsyncResource'
import api from '../../api'

function Workout() {
  const { account } = useAuth()
  const load = useCallback(async signal => {
    const response = await api.get('/plans/client/'+account.id+'/active', { signal })
    return response.data?.id ? response.data : null
  }, [account.id])
  const { data: plan, loading, error: loadError, reload } = useAsyncResource(load, null)
  const genericPlans = ['Începător — Full Body', 'Cardio & Condiție Fizică', 'Forță — Intermediar']
  if (loadError) return <ErrorState error={loadError} onRetry={reload} />

  return (
    <>
        <div className="page-header">
          <h2>Planul meu de antrenament</h2>
          <p className="subtitle">Creat de antrenorul tău personal.</p>
        </div>

        <div className="card">
          <div className="card-header">
            <h3>{plan ? `Plan activ: ${plan.tipPlan}` : 'Niciun plan activ'}</h3>
            {plan && <span className="badge badge-active">Status: {plan.status}</span>}
          </div>

          {loading ? (
            <LoadingState>Se încarcă planul...</LoadingState>
          ) : plan ? (
            <table className="table">
              <thead>
                <tr>
                  <th>#</th>
                  <th>Exercițiu</th>
                  <th>Serii</th>
                  <th>Repetări</th>
                </tr>
              </thead>
              <tbody>
                {plan.exercitii.map((ex, i) => (
                  <tr key={i}>
                    <td>
                      <div className="ex-number">{i + 1}</div>
                    </td>
                    <td style={{ fontWeight: '500' }}>{ex.nume}</td>
                    <td>{ex.serii}</td>
                    <td>{ex.repetari}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          ) : (
            <EmptyState>
              Nu ai un plan activ momentan. Cere un plan antrenorului tău sau urmărește planurile generice.
            </EmptyState>
          )}
        </div>

        <div className="card">
          <div className="card-header">
            <h3>Planuri generale</h3>
          </div>
          {genericPlans.map((planText, i) => (
            <div className="generic-plan-row" key={i}>
              <span>{planText}</span>
              <button className="btn-secondary">Vezi</button>
            </div>
          ))}
        </div>
      </>
  );
}

export default Workout;
