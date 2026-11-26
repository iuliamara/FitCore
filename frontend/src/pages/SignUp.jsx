import { useState } from 'react';
import { signup } from '../../api';

function SignUp({ onNavigate }) {
    // Stări pentru atributele clasei User și Client
    const [name, setName] = useState('');
    const [email, setEmail] = useState('');
    const [password, setPassword] = useState('');
    const [confirm, setConfirm] = useState('');
    const [error, setError] = useState('');
    const [loading, setLoading] = useState(false);

    const handleSignUp = async () => {
        setError('');

        // 1. Validări Frontend
        if (!name || !email || !password) {
            setError('Toate câmpurile sunt obligatorii.');
            return;
        }

        if (password !== confirm) {
            setError('Parolele nu coincid.');
            return;
        }

        if ([...password].length < 12 || new TextEncoder().encode(password).length > 72) {
            setError('Parola trebuie să aibă minimum 12 caractere și maximum 72 de octeți UTF-8.');
            return;
        }

        setLoading(true);

        try {
            await signup({ nume: name, email, password });
            setLoading(false);
            
            // 4. Navigare către pasul următor (UC-9: Completare profil)
            onNavigate('profile');

        } catch (err) {
            setLoading(false);
            // Afișăm eroarea primită de la Spring Boot (ex: "Email deja utilizat")
            setError(err.response?.status === 409 ? 'Emailul nu este disponibil.' : 'Verifică datele și conexiunea cu serverul.');
        }
    };

    return (
        <div className="auth-container">
            <div className="auth-box">
                <h1 className="logo">FitCore</h1>
                <h2>Creează cont nou</h2>
                <p className="subtitle">Începe călătoria ta fitness</p>

                {error && (
                    <div className="error-message" style={{ 
                        background: '#fcebeb', color: '#a32d2d', padding: '10px', 
                        borderRadius: '8px', marginBottom: '12px', fontSize: '13px' 
                    }}>
                        {error}
                    </div>
                )}

                <div className="form-group">
                    <label>Nume complet</label>
                    <input
                        type="text"
                        placeholder="Ex: Ion Popescu"
                        value={name}
                        onChange={e => setName(e.target.value)}
                    />
                </div>

                <div className="form-group">
                    <label>Email</label>
                    <input
                        type="email"
                        placeholder="nume@exemplu.com"
                        value={email}
                        onChange={e => setEmail(e.target.value)}
                    />
                </div>

                <div className="form-group">
                    <label>Parolă</label>
                    <input
                        type="password"
                        placeholder="••••••••"
                        value={password}
                        onChange={e => setPassword(e.target.value)}
                    />
                </div>

                <div className="form-group">
                    <label>Confirmă parola</label>
                    <input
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
                    <button className="btn-secondary" onClick={() => onNavigate('login')}>
                        Autentifică-te
                    </button>
                </p>
            </div>
        </div>
    );
}

export default SignUp;
