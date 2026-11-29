import axios from 'axios';

const api = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL || 'http://localhost:8080',
  timeout: 5000,
  headers: { Accept: 'application/json' },
});

export async function checkUsername(username, config = {}) {
  const { data } = await api.get('/api/v1/usernames/check', {
    params: { username },
    signal: config.signal,
  });
  return data;
}
