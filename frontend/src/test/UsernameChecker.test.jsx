import { act, fireEvent, render, screen } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import UsernameChecker from '../pages/UsernameChecker.jsx';
import { checkUsername } from '../services/usernameService.js';

vi.mock('../services/usernameService.js', () => ({
  checkUsername: vi.fn(),
}));

function response(username, available, responseTimeMs = 1.85) {
  return {
    username,
    available,
    message: available ? 'Username is available' : 'Username is already taken',
    responseTimeMs,
  };
}

function deferred() {
  let resolve;
  let reject;
  const promise = new Promise((resolvePromise, rejectPromise) => {
    resolve = resolvePromise;
    reject = rejectPromise;
  });
  return { promise, resolve, reject };
}

describe('UsernameChecker', () => {
  beforeEach(() => {
    vi.useFakeTimers();
    checkUsername.mockReset();
  });

  it('renders a labeled username input and the initial status', () => {
    render(<UsernameChecker />);

    expect(screen.getByRole('textbox', { name: 'Username' })).toBeInTheDocument();
    expect(screen.getByText('Ready when you are')).toBeInTheDocument();
  });

  it('waits for the 350 ms debounce before checking', async () => {
    checkUsername.mockResolvedValue(response('river', true));
    render(<UsernameChecker />);
    fireEvent.change(screen.getByRole('textbox', { name: 'Username' }), { target: { value: 'river' } });

    await act(async () => { await vi.advanceTimersByTimeAsync(349); });
    expect(checkUsername).not.toHaveBeenCalled();

    await act(async () => { await vi.advanceTimersByTimeAsync(1); });
    expect(checkUsername).toHaveBeenCalledWith('river', expect.objectContaining({ signal: expect.any(AbortSignal) }));
    expect(screen.getByText('That handle is available')).toBeInTheDocument();
    expect(screen.getByText('1.85 ms')).toBeInTheDocument();
  });

  it('shows the available response', async () => {
    checkUsername.mockResolvedValue(response('river', true));
    render(<UsernameChecker />);
    fireEvent.change(screen.getByRole('textbox', { name: 'Username' }), { target: { value: 'river' } });

    await act(async () => { await vi.advanceTimersByTimeAsync(350); });

    expect(screen.getByText('That handle is available')).toBeInTheDocument();
    expect(screen.getByText('Looks like you can claim this one.')).toBeInTheDocument();
  });

  it('shows the taken response', async () => {
    checkUsername.mockResolvedValue(response('Ronit', false));
    render(<UsernameChecker />);
    fireEvent.change(screen.getByRole('textbox', { name: 'Username' }), { target: { value: 'Ronit' } });

    await act(async () => { await vi.advanceTimersByTimeAsync(350); });

    expect(screen.getByText('This handle is taken')).toBeInTheDocument();
  });

  it('shows invalid feedback and makes no API request for invalid input', async () => {
    render(<UsernameChecker />);
    fireEvent.change(screen.getByRole('textbox', { name: 'Username' }), { target: { value: 'river@home' } });

    expect(screen.getByText('Use letters, numbers, and underscores only.')).toBeInTheDocument();
    await act(async () => { await vi.advanceTimersByTimeAsync(500); });

    expect(checkUsername).not.toHaveBeenCalled();
  });

  it('shows a server validation response as invalid input', async () => {
    checkUsername.mockRejectedValue({ response: { status: 400, data: { message: 'Invalid username' } } });
    render(<UsernameChecker />);
    fireEvent.change(screen.getByRole('textbox', { name: 'Username' }), { target: { value: 'river' } });

    await act(async () => { await vi.advanceTimersByTimeAsync(350); });

    expect(screen.getByText('Check the format')).toBeInTheDocument();
    expect(screen.getByText('Invalid username')).toBeInTheDocument();
  });

  it('shows API failures', async () => {
    checkUsername.mockRejectedValue(new Error('offline'));
    render(<UsernameChecker />);
    fireEvent.change(screen.getByRole('textbox', { name: 'Username' }), { target: { value: 'river' } });

    await act(async () => { await vi.advanceTimersByTimeAsync(350); });

    expect(screen.getByText('Couldn’t complete the check')).toBeInTheDocument();
  });

  it('aborts the previous request when the input changes', async () => {
    checkUsername.mockImplementation(() => new Promise(() => {}));
    render(<UsernameChecker />);
    const input = screen.getByRole('textbox', { name: 'Username' });
    fireEvent.change(input, { target: { value: 'first' } });
    await act(async () => { await vi.advanceTimersByTimeAsync(350); });
    const firstSignal = checkUsername.mock.calls[0][1].signal;
    expect(firstSignal.aborted).toBe(false);

    fireEvent.change(input, { target: { value: 'second' } });

    expect(firstSignal.aborted).toBe(true);
  });

  it('does not let an older response overwrite a newer result', async () => {
    const oldRequest = deferred();
    const newRequest = deferred();
    checkUsername.mockImplementationOnce(() => oldRequest.promise).mockImplementationOnce(() => newRequest.promise);
    render(<UsernameChecker />);
    const input = screen.getByRole('textbox', { name: 'Username' });

    fireEvent.change(input, { target: { value: 'first' } });
    await act(async () => { await vi.advanceTimersByTimeAsync(350); });
    fireEvent.change(input, { target: { value: 'second' } });
    await act(async () => { await vi.advanceTimersByTimeAsync(350); });

    await act(async () => { newRequest.resolve(response('second', false, 2.2)); });
    expect(screen.getByText('This handle is taken')).toBeInTheDocument();

    await act(async () => { oldRequest.resolve(response('first', true, 1.1)); });
    expect(screen.getByText('This handle is taken')).toBeInTheDocument();
    expect(screen.queryByText('That handle is available')).not.toBeInTheDocument();
  });
});
