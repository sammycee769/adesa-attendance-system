import { fireEvent, render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, expect, it, vi } from 'vitest';
import { VendorReferralsPage } from './VendorReferralsPage';

const api = vi.hoisted(() => vi.fn());
vi.mock('../../api/client', () => ({ apiRequest: api }));
vi.mock('../../auth/AuthProvider', () => ({
  useAuth: () => ({ user: { fullName: 'Test Employee' } }),
}));
afterEach(() => vi.unstubAllGlobals());

it('lets staff submit the screenshot fields with permission without loading received referrals', async () => {
  const { apiRequest } = await vi.importActual<typeof import('../../api/client')>('../../api/client');
  const fetchRequest = vi.fn(async (url: string, options?: RequestInit) => {
    if (url.endsWith('/auth/csrf')) return Response.json({ token: 'test-csrf-token' });
    const body = JSON.parse(String(options?.body));
    if (typeof body !== 'object' || body === null) {
      return Response.json({ message: 'Request body or parameter is malformed' }, { status: 400 });
    }
    return new Response(null, { status: 204 });
  });
  vi.stubGlobal('fetch', fetchRequest);
  api.mockReset()
    .mockResolvedValueOnce({ canReview: false, acceptingReferrals: true })
    .mockImplementationOnce(apiRequest);
  const user = userEvent.setup();
  render(<MemoryRouter initialEntries={['/vendor-referrals?view=received']}><VendorReferralsPage /></MemoryRouter>);
  const submit = await screen.findByRole('button', { name: 'Submit referral' });
  expect(screen.getByRole('textbox', { name: 'Full name' })).toHaveValue('Test Employee');
  expect(screen.queryByRole('button', { name: 'Received referrals' })).not.toBeInTheDocument();

  const fields = [
    ['Department', 'Operations'], ['Artisan or company name', 'Example Joinery'],
    ['Vendor phone or WhatsApp number', '08001234567'], ['Trade or services offered', 'Cabinet making'],
    ['Where is the vendor based?', 'Ikeja'], ['Which locations can the vendor work in?', 'Ikeja and Ibese'],
  ] as const;
  for (const [name, value] of fields) {
    fireEvent.change(screen.getByLabelText(name), { target: { value } });
  }
  await user.selectOptions(screen.getByLabelText('Have you worked with them directly?'), 'yes');
  fireEvent.change(screen.getByLabelText('Briefly describe the job'), { target: { value: 'Built office cabinets' } });
  await user.click(submit);
  expect(api).toHaveBeenCalledTimes(1);
  await user.click(screen.getByRole('checkbox', { name: /vendor has agreed/i }));
  await user.click(submit);
  expect(await screen.findByRole('heading', { name: 'Your vendor referral was submitted.' })).toHaveFocus();
  expect(screen.queryByRole('button', { name: 'Submit referral' })).not.toBeInTheDocument();
  const request = fetchRequest.mock.calls.find(([url]) => url.endsWith('/vendor-referrals'))?.[1];
  expect(request?.method).toBe('POST');
  expect(JSON.parse(String(request?.body))).toMatchObject({
    department: 'Operations', vendorName: 'Example Joinery', phone: '08001234567', trade: 'Cabinet making',
    baseLocation: 'Ikeja', workLocations: 'Ikeja and Ibese', workedDirectly: true,
    jobDescription: 'Built office cabinets', workLink: '', permissionConfirmed: true,
  });
  await user.click(screen.getByRole('button', { name: 'Submit another referral' }));
  expect(screen.getByLabelText('Department')).toHaveValue('');
  expect(screen.getByLabelText('Artisan or company name')).toHaveValue('');
  expect(screen.getByRole('checkbox', { name: /vendor has agreed/i })).not.toBeChecked();
});

it('opens received referrals for the designated reviewer from the notification link', async () => {
  api.mockReset().mockResolvedValueOnce({ canReview: true, acceptingReferrals: true }).mockResolvedValueOnce({
    nextCursor: null,
    referrals: [{
      id: 'sample-referral',
      submittedAt: '2026-12-08T09:00:00Z',
      answers: {
        staffName: 'Test Employee', department: 'Operations', vendorName: 'Example Joinery', phone: '08001234567',
        trade: 'Cabinet making', baseLocation: 'Ikeja', workLocations: 'Ikeja and Ibese',
        workedDirectly: false, jobDescription: '', workLink: 'https://example.test/portfolio', permissionConfirmed: true,
      },
    }],
  });
  const user = userEvent.setup();
  render(<MemoryRouter initialEntries={['/vendor-referrals?view=received']}><VendorReferralsPage /></MemoryRouter>);
  expect(await screen.findByRole('button', { name: 'Received referrals' })).toHaveAttribute('aria-pressed', 'true');
  await user.click(await screen.findByText('Example Joinery'));
  expect(screen.getByText('Test Employee · Operations')).toBeVisible();
  expect(screen.getByText('08001234567')).toBeVisible();
  expect(screen.getByRole('link', { name: 'Open past work link' })).toHaveAttribute('href', 'https://example.test/portfolio');
});
