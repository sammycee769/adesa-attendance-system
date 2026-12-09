import { act, render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, expect, it, vi } from 'vitest';
import { apiDownload, apiRequest, resetCsrfBootstrap } from '../api/client';
import { ActionFeedback } from './ActionFeedback';

afterEach(() => {
  vi.unstubAllGlobals();
  resetCsrfBootstrap();
});

it('shows progress, then confirms an accepted action', async () => {
  let finish: (response: Response) => void = () => { throw new Error('Request did not start'); };
  vi.stubGlobal('fetch', vi.fn(async (url: string) => {
    if (url.endsWith('/auth/csrf')) return Response.json({ token: 'test-csrf' });
    return new Promise<Response>(resolve => { finish = resolve; });
  }));
  const user = userEvent.setup();
  render(<>
    <ActionFeedback />
    <button onClick={() => { void apiRequest('/api/v1/fixture', { method: 'POST', body: { value: 1 } }); }}>
      Save fixture
    </button>
  </>);
  await user.click(screen.getByRole('button', { name: 'Save fixture' }));
  expect(await screen.findByText('Working…')).toBeVisible();
  expect(screen.queryByText('Action completed.')).not.toBeInTheDocument();
  await act(async () => finish(new Response(null, { status: 204 })));
  expect(screen.getByRole('status')).toHaveTextContent('Action completed.');
  expect(screen.queryByText('Working…')).not.toBeInTheDocument();
});

it('shows failure for a rejected action, while requests with local feedback stay quiet', async () => {
  vi.stubGlobal('fetch', vi.fn(async (url: string) => {
    if (url.endsWith('/auth/csrf')) return Response.json({ token: 'test-csrf' });
    return Response.json({ message: 'Fixture validation failed.' }, { status: 400 });
  }));
  render(<ActionFeedback />);
  await act(async () => {
    await expect(apiRequest('/api/v1/fixture', { method: 'POST', feedback: false })).rejects.toThrow('Fixture validation failed.');
  });
  expect(screen.getByRole('status')).toBeEmptyDOMElement();
  await act(async () => {
    await expect(apiRequest('/api/v1/fixture', { method: 'PATCH' })).rejects.toThrow('Fixture validation failed.');
  });
  expect(screen.getByRole('status')).toHaveTextContent('Action could not be completed.');
  expect(screen.queryByText('Action completed.')).not.toBeInTheDocument();
});

it('confirms an available download and keeps background reads quiet', async () => {
  vi.stubGlobal('fetch', vi.fn(async (url: string) => {
    if (url.endsWith('/export')) return new Response('%PDF', { headers: { 'Content-Type': 'application/pdf' } });
    return Response.json({});
  }));
  render(<ActionFeedback />);
  await act(async () => { await apiRequest('/api/v1/fixture'); });
  expect(screen.getByRole('status')).toBeEmptyDOMElement();
  await act(async () => { await apiDownload('/api/v1/fixture/export'); });
  expect(screen.getByRole('status')).toHaveTextContent('Download is ready.');
});
