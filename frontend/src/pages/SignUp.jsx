import { InlineAlert } from '../components/feedback/Feedback'
import { useState } from 'react'
import { Link, useNavigate } from 'react-router'
import { isCancel } from 'axios'
import { useAuth } from '../auth/useAuth'

function SignUp() {
  const navigate = useNavigate()
  const { register, pending } = useAuth()
  const [name, setName] = useState('')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [confirm, setConfirm] = useState('')
  const [error, setError] = useState('')
  const loading = pending === 'register'
  const handleSignUp = async () => {
    setError('')
    if (!name || !email || !password) { setError('Toate câmpurile sunt obligatorii.'); return }
    if (password !== confirm) { setError('Parolele nu coincid.'); return }
    if ([...password].length < 12 || new TextEncoder().encode(password).length > 72) { setError('Parola trebuie să aibă minimum 12 caractere și maximum 72 de octeți UTF-8.'); return }
    try { await register({ nume: name, email, password }); navigate('/member/profile', { replace: true }) }
    catch (failure) { if (!isCancel(failure)) setError(failure.response?.status === 409 ? 'Emailul nu este disponibil.' : 'Verifică datele și conexiunea cu serverul.') }
  }

    return (
        <>

                <h2>Creează cont nou</h2>
                <p className="subtitle">Începe călătoria ta fitness</p>

                <InlineAlert>{error}</InlineAlert>

                <div className="form-group">
                    <label htmlFor="signup-field-1">Nume complet</label>
                    <input id="signup-field-1"
                        type="text"
                        placeholder="Ex: Ion Popescu"
                        value={name}
                        onChange={e => setName(e.target.value)}
                    />
                </div>

                <div className="form-group">
                    <label htmlFor="signup-field-2">Email</label>
                    <input id="signup-field-2"
                        type="email"
                        placeholder="nume@exemplu.com"
                        value={email}
                        onChange={e => setEmail(e.target.value)}
                    />
                </div>

                <div className="form-group">
                    <label htmlFor="signup-field-3">Parolă</label>
                    <input id="signup-field-3"
                        type="password"
                        placeholder="••••••••"
                        value={password}
                        onChange={e => setPassword(e.target.value)}
                    />
                </div>

                <div className="form-group">
                    <label htmlFor="signup-field-4">Confirmă parola</label>
                    <input id="signup-field-4"
                        type="password"
                        placeholder="••••••••"
                        value={confirm}
                        onChange={e => setConfirm(e.target.value)}
                    />
                </div>

                <button
                    className="btn-primary"
                    onClick={handleSignUp}
                    disabled={loading}
                    style={{ opacity: loading ? 0.7 : 1, width: '100%', cursor: 'pointer' }}
                >
                    {loading ? 'Se procesează...' : 'Creează cont'}
                </button>

                <p className="auth-switch">
                    Ai deja cont?{' '}
                    <Link className="btn-secondary" to="/login">
                        Autentifică-te
                    </Link>
                </p>
            </>
    );
}

export default SignUp;
