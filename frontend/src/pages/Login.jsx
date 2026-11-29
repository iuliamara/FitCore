import { InlineAlert } from '../components/feedback/Feedback'
import { useState } from 'react'
import { Link, useNavigate } from 'react-router'
import { isCancel } from 'axios'
import { useAuth } from '../auth/useAuth'
import { dashboardFor } from '../app/routing/navigation'

function Login() {
  const navigate = useNavigate()
  const { login, pending } = useAuth()
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState('')
  const loading = pending === 'login'
  const handleLogin = async event => {
    event.preventDefault(); setError('')
    try { const account = await login(email, password); navigate(dashboardFor(account.rol), { replace: true }) }
    catch (failure) { if (!isCancel(failure)) setError(failure.response?.status === 401 ? 'Email sau parolă incorectă.' : 'Autentificarea nu a reușit. Verifică datele și conexiunea.') }
  }

  return (
    <>

        <h2>Autentificare</h2>
        <p className="subtitle">Introdu datele contului tău</p>

        <InlineAlert>{error}</InlineAlert>

        <form onSubmit={handleLogin}>
          <div className="form-group">
            <label htmlFor="login-field-1">Email</label>
            <input id="login-field-1"
              type="email"
              placeholder="nume@exemplu.com"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              required
            />
          </div>

          <div className="form-group">
            <label htmlFor="login-field-2">Parolă</label>
            <input id="login-field-2"
              type="password"
              placeholder="••••••••"
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              required
            />
          </div>

          <button
            type="submit"
            className="btn-primary"
            disabled={loading}
            style={{ width: '100%', marginTop: '10px' }}
          >
            {loading ? 'Se încarcă...' : 'Conectare'}
          </button>
        </form>

        <p className="auth-switch">
          Nu ai cont? <Link to="/signup" className="btn-link">Înregistrează-te</Link>
        </p>
      </>
  );
}

export default Login;
