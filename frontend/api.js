import axios from 'axios';

const API_URL = '';
const api = axios.create({ baseURL: '/api', withCredentials: true });
let account = null;
let csrfPromise;
const listeners = new Set();

// Remove the legacy, credential-bearing cache. Server /me is authoritative.
localStorage.removeItem('user');
localStorage.removeItem('userId');
export const getCurrentUser = () => account;
export const setCurrentUser = (user) => {
    account = user;
    listeners.forEach(listener => listener(user));
};
export const subscribeToSession = (listener) => {
    listeners.add(listener);
    return () => listeners.delete(listener);
};
const csrf = () => {
    csrfPromise ??= axios.get('/api/auth/csrf', { withCredentials: true })
        .then(response => response.data).catch(error => { csrfPromise = undefined; throw error; });
    return csrfPromise;
};
api.interceptors.request.use(async config => {
    if (!['get', 'head', 'options'].includes(config.method)) {
        const token = await csrf();
        config.headers[token.headerName] = token.token;
    }
    return config;
});
api.interceptors.response.use(response => response, async error => {
    const { response, config } = error;
    if (response?.status === 403 && response.data?.error === 'CSRF_INVALID' && !config.csrfRetried) {
        csrfPromise = undefined;
        return api({ ...config, csrfRetried: true });
    }
    if (response?.status === 401 && config.url !== '/auth/login') {
        csrfPromise = undefined;
        setCurrentUser(null);
    }
    if (response?.status === 403) {
        window.dispatchEvent(new CustomEvent('fitcore-permission-denied'));
    }
    return Promise.reject(error);
});
export default api;

export const businessErrorMessage = (error, fallback) => ({
    INVALID_REQUEST: 'Verifică datele introduse.',
    ACCESS_DENIED: 'Nu ai permisiunea necesară pentru această acțiune.',
    NOT_FOUND: 'Elementul selectat nu mai este disponibil.',
    RESOURCE_CONFLICT: 'Acțiunea nu poate fi finalizată deoarece există date asociate.',
    CLASS_FULL: 'Clasa este deja completă.',
    RESERVATION_ALREADY_EXISTS: 'Ești deja înscris la această clasă.',
}[error.response?.data?.error] || fallback);

export const restoreSession = async () => {
    try { const response = await api.get('/auth/me'); setCurrentUser(response.data); }
    catch (error) { if (error.response?.status !== 401) throw error; }
    return account;
};
export const logout = async () => {
    await api.post('/auth/logout');
    csrfPromise = undefined;
    setCurrentUser(null);
};

export const login = async (email, password) => {
    const response = await api.post('/auth/login', { email, password });
    csrfPromise = undefined;
    setCurrentUser(response.data);
    return response;
};

export const signup = async (clientData) => {
    const response = await api.post('/auth/signup', clientData);
    csrfPromise = undefined;
    setCurrentUser(response.data);
    return response;
};

export const getTipuriAbonament = async () => {
    return await api.get(`${API_URL}/abonamente/tipuri`);
};

export const getRezervari = async (userId) => {
    return await api.get(`${API_URL}/rezervari/user/${userId}`);
};

export const cancelRezervare = async (rezervareId) => {
    return await api.delete(`${API_URL}/rezervari/${rezervareId}`);
};

export const getAntrenori = async () => {
    return await api.get(`${API_URL}/utilizatori/antrenori`);
};

export const solicitaAntrenor = async (trainerId) => {
    return await api.post(`${API_URL}/colaborari/solicita`, { trainerId });
};

export const getAntrenorActiv = async (clientId) => {
    return await api.get(`${API_URL}/colaborari/activ/${clientId}`);
};

export const getPendingTrainerIds = async (clientId) => {
    return await api.get(`${API_URL}/colaborari/client/${clientId}/pending-trainers`);
};

export const getPendingRequests = async (trainerId) => {
    return await api.get(`${API_URL}/colaborari/trainer/${trainerId}/pending`);
};

export const getActiveClients = async (trainerId) => {
    return await api.get(`${API_URL}/colaborari/trainer/${trainerId}/accepted`);
};

export const getTrainerDashboardStats = async (trainerId) => {
    return await api.get(`${API_URL}/trainer/${trainerId}/dashboard-stats`);
};

export const getTrainerUpcomingClasses = async (trainerId) => {
    return await api.get(`${API_URL}/trainer/${trainerId}/upcoming-classes`);
};

export const createTrainingPlan = async (planData) => {
    return await api.post(`${API_URL}/plans`, planData);
};

export const getTrainerPlans = async (trainerId) => {
    return await api.get(`${API_URL}/plans/trainer/${trainerId}`);
};

export const getActivePlanForClient = async (clientId) => {
    return await api.get(`${API_URL}/plans/client/${clientId}/active`);
};

export const acceptRequest = async (colaborareId) => {
    return await api.put(`${API_URL}/colaborari/${colaborareId}/accept`);
};

export const rejectRequest = async (colaborareId) => {
    return await api.put(`${API_URL}/colaborari/${colaborareId}/reject`);
};
