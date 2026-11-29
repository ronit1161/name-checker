import { useEffect, useState } from 'react';
import axios from 'axios';
import { checkUsername } from '../services/usernameService.js';
import { validateUsername } from '../utils/username.js';

export default function useUsernameCheck(username) {
  const [result, setResult] = useState({ status: 'idle', data: null, error: '' });

  useEffect(() => {
    if (!username) {
      setResult({ status: 'idle', data: null, error: '' });
      return undefined;
    }

    const validationError = validateUsername(username);
    if (validationError) {
      setResult({ status: 'invalid', data: null, error: validationError });
      return undefined;
    }

    const controller = new AbortController();
    let isCurrentRequest = true;
    setResult({ status: 'checking', data: null, error: '' });
    const timer = window.setTimeout(async () => {
      try {
        const data = await checkUsername(username, { signal: controller.signal });
        if (isCurrentRequest) {
          setResult({ status: data.available ? 'available' : 'taken', data, error: '' });
        }
      } catch (error) {
        if (axios.isCancel(error) || error.code === 'ERR_CANCELED') return;
        if (isCurrentRequest && error.response?.status === 400) {
          setResult({
            status: 'invalid',
            data: null,
            error: error.response.data?.message || 'This username does not meet the configured requirements.',
          });
        } else if (isCurrentRequest) {
          setResult({ status: 'error', data: null, error: 'The checker could not reach the server. Try again.' });
        }
      }
    }, 350);

    return () => {
      isCurrentRequest = false;
      window.clearTimeout(timer);
      controller.abort();
    };
  }, [username]);

  return result;
}
