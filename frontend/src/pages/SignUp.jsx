import { useState } from 'react';
import axios from 'axios';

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

        if (password.length < 6) {
            setError('Parola trebuie să aibă cel puțin 6 caractere.');
            return;
        }

        setLoading(true);

        try {
            // 2. Apel către Backend-ul Java (Port 8080)
            // Obiectul trimis corespunde entităților User/Client din Java
            const response = await axios.post('http://localhost:8081/api/auth/signup', {
                nume: name,           // Mapat pe 'nume' din clasa User
                email: email,         // Mapat pe 'email' din clasa User
                parola: password,      // Mapat pe 'parola' din clasa User
                rol: 'CLIENT',        // Discriminator pentru tabelul users
                greutate: 0,          // Atribut specific clasei Client
                inaltime: 0,          // Atribut specific clasei Client
                obiectiv: 'tonifiere' // Valoare implicită pentru starea obiectului
            });

            // 3. Persistarea sesiunii locale
            // Salvăm obiectul returnat (care conține și ID-ul generat de DB)
            localStorage.setItem('user', JSON.stringify(response.data));
            
            setLoading(false);
            
            // 4. Navigare către pasul următor (UC-9: Completare profil)
            onNavigate('profile');

        } catch (err) {
            setLoading(false);
            // Afișăm eroarea primită de la Spring Boot (ex: "Email deja utilizat")
            setError(err.response?.data || 'Eroare la conexiunea cu serverul FitCore.');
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