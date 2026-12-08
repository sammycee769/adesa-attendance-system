import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, useLocation } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { Layout } from './Layout';

const auth = vi.hoisted(() => ({ role: 'ADMIN', signOut: vi.fn(), access: vi.fn() }));
vi.mock('../api/client', () => ({ apiRequest: auth.access }));
vi.mock('../auth/AuthProvider', () => ({
  useAuth: () => ({ user: { id: 'fixture', role: auth.role, fullName: 'Admin With A Long Display Name', employeeNumber: 'ADMIN-001' }, signOut: auth.signOut }),
}));

function CurrentPage() { return <p data-testid="current-page">{useLocation().pathname}</p>; }
function showLayout() {
  return render(<MemoryRouter><Layout><CurrentPage /></Layout></MemoryRouter>);
}

describe('responsive application navigation', () => {
  beforeEach(() => { auth.role = 'ADMIN'; auth.signOut.mockReset(); auth.access.mockReset().mockResolvedValue({ allowed: false }); });

  it('opens the menu and closes it with Escape, returning focus to the toggle', async () => {
    const user = userEvent.setup();
    showLayout();
    expect(screen.getByRole('link', { name: 'Recurring Payments' })).toHaveAttribute('href', '/recurring-payments');
    const menu = screen.getByRole('button', { name: 'Menu' });
    expect(menu).toHaveAttribute('aria-expanded', 'false');
    expect(menu).toHaveAttribute('aria-controls', 'app-navigation');
    await user.click(menu);
    expect(menu).toHaveAttribute('aria-expanded', 'true');
    await user.click(screen.getByRole('link', { name: 'Employees' }));
    expect(screen.getByTestId('current-page')).toHaveTextContent('/employees');
    expect(menu).toHaveAttribute('aria-expanded', 'false');
    await user.click(menu);
    screen.getByRole('link', { name: 'Devices' }).focus();
    await user.keyboard('{Escape}');
    expect(menu).toHaveAttribute('aria-expanded', 'false');
    expect(menu).toHaveFocus();
  });

  it('keeps administrator links out of the employee menu', () => {
    auth.role = 'EMPLOYEE';
    showLayout();
    expect(screen.queryByRole('link', { name: 'Employees' })).not.toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Devices' })).not.toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Media Boards' })).not.toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Vendor Referrals' })).toHaveAttribute('href', '/vendor-referrals');
    expect(screen.getByRole('link', { name: 'Recurring Payments' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Device' })).toBeInTheDocument();
  });

  it('shows Media Boards for an authorized employee without granting admin navigation', async () => {
    auth.role = 'EMPLOYEE';
    auth.access.mockResolvedValue({ allowed: true, category: 'OPERATOR' });
    showLayout();
    expect(await screen.findByRole('link', { name: 'Media Boards' })).toHaveAttribute('href', '/media/boards');
    expect(screen.queryByRole('link', { name: 'Employees' })).not.toBeInTheDocument();
  });
});
