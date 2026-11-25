import axios from 'axios';

const API_URL = 'http://localhost:8081/api';

export const login = async (email, parola, rol) => {
    return await axios.post(`${API_URL}/auth/login`, { email, parola, rol });
};

export const signup = async (clientData) => {
    return await axios.post(`${API_URL}/auth/signup`, clientData);
};

export const getTipuriAbonament = async () => {
    return await axios.get(`${API_URL}/abonamente/tipuri`);
};

export const getRezervari = async (userId) => {
    return await axios.get(`${API_URL}/rezervari/user/${userId}`);
};

export const cancelRezervare = async (rezervareId) => {
    return await axios.delete(`${API_URL}/rezervari/${rezervareId}`);
};

export const getAntrenori = async () => {
    return await axios.get(`${API_URL}/utilizatori/antrenori`);
};

export const solicitaAntrenor = async (clientId, trainerId) => {
    return await axios.post(`${API_URL}/colaborari/solicita`, { clientId, trainerId });
};

export const getAntrenorActiv = async (clientId) => {
    return await axios.get(`${API_URL}/colaborari/activ/${clientId}`);
};

export const getPendingTrainerIds = async (clientId) => {
    return await axios.get(`${API_URL}/colaborari/client/${clientId}/pending-trainers`);
};

export const getPendingRequests = async (trainerId) => {
    return await axios.get(`${API_URL}/colaborari/trainer/${trainerId}/pending`);
};

export const getActiveClients = async (trainerId) => {
    return await axios.get(`${API_URL}/colaborari/trainer/${trainerId}/accepted`);
};

export const getTrainerDashboardStats = async (trainerId) => {
    return await axios.get(`${API_URL}/trainer/${trainerId}/dashboard-stats`);
};

export const getTrainerUpcomingClasses = async (trainerId) => {
    return await axios.get(`${API_URL}/trainer/${trainerId}/upcoming-classes`);
};

export const createTrainingPlan = async (planData) => {
    return await axios.post(`${API_URL}/plans`, planData);
};

export const getTrainerPlans = async (trainerId) => {
    return await axios.get(`${API_URL}/plans/trainer/${trainerId}`);
};

export const getActivePlanForClient = async (clientId) => {
    return await axios.get(`${API_URL}/plans/client/${clientId}/active`);
};

export const acceptRequest = async (colaborareId) => {
    return await axios.put(`${API_URL}/colaborari/${colaborareId}/accept`);
};

export const rejectRequest = async (colaborareId) => {
    return await axios.put(`${API_URL}/colaborari/${colaborareId}/reject`);
};