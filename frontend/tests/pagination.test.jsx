import { describe, it, expect, vi } from 'vitest';
import { render, screen, fireEvent, cleanup } from '@testing-library/react';
import Pagination from '../src/components/Pagination.jsx';
import { LocaleProvider } from '../src/i18n.jsx';

function renderPagination(overrides = {}) {
  const props = {
    page: 2,
    pageCount: 3,
    firstItem: 9,
    lastItem: 16,
    total: 20,
    onPageChange: vi.fn(),
    ...overrides,
  };
  render(
    <LocaleProvider>
      <Pagination {...props} />
    </LocaleProvider>,
  );
  return props;
}

describe('Pagination (pagination.test.jsx)', () => {
  it('shows the current page, range, and polite status', () => {
    renderPagination();

    expect(
      screen.getByRole('navigation', { name: 'Paginación de actividad' }),
    ).toBeInTheDocument();
    expect(
      screen.getByRole('button', { name: 'Página 2' }),
    ).toHaveAttribute('aria-current', 'page');
    expect(
      screen.getByRole('status'),
    ).toHaveTextContent('Página 2 de 3 · 9–16 de 20');
  });

  it('moves to the requested page and disables the unavailable direction', () => {
    const props = renderPagination();

    fireEvent.click(screen.getByRole('button', { name: 'Página siguiente' }));
    expect(props.onPageChange).toHaveBeenCalledWith(3);

    cleanup();
    renderPagination({ page: 1 });
    expect(screen.getByRole('button', { name: 'Página anterior' })).toBeDisabled();
  });

  it('collapses distant pages and hides itself for a single page', () => {
    renderPagination({ page: 5, pageCount: 10, firstItem: 33, lastItem: 40, total: 76 });

    expect(screen.getByRole('button', { name: 'Página 1' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Página 10' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Página 3' })).not.toBeInTheDocument();
    expect(screen.getAllByText('…')).toHaveLength(2);

    const { container } = render(
      <LocaleProvider>
        <Pagination page={1} pageCount={1} firstItem={1} lastItem={6} total={6} onPageChange={vi.fn()} />
      </LocaleProvider>,
    );
    expect(container.querySelector('.pagination')).toBeNull();
  });
});
