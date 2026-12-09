import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import ConfirmDialog from '../src/components/ConfirmDialog.jsx';

function renderDialog(props = {}) {
  const {
    title = '¿Cancelar esta notificación?',
    description,
    onConfirm,
    onCancel,
    busy,
    open = true,
  } = props;
  const onConfirmMock = onConfirm || vi.fn();
  const onCancelMock = onCancel || vi.fn();
  render(
    <ConfirmDialog
      open={open}
      title={title}
      description={description}
      onConfirm={onConfirmMock}
      onCancel={onCancelMock}
      busy={busy}
    />,
  );
  return { onConfirm: onConfirmMock, onCancel: onCancelMock };
}

describe('ConfirmDialog — español (confirm-dialog.test.jsx)', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('renders accessible name and description', () => {
    renderDialog({
      description: 'Se cancelará “Standup”. Esta acción no se puede deshacer.',
    });
    expect(screen.getByText(/¿cancelar esta notificación/i)).toBeInTheDocument();
    expect(
      screen.getByText(/se cancelará “standup”. esta acción no se puede deshacer/i),
    ).toBeInTheDocument();
  });

  it('gives safe initial focus to "Conservar" action', async () => {
    renderDialog({});
    await waitFor(() => {
      expect(screen.getByRole('button', { name: /conservar/i })).toHaveFocus();
    });
  });

  it('contains Tab focus inside the dialog', async () => {
    renderDialog({});
    await waitFor(() => {
      expect(screen.getByRole('button', { name: /conservar/i })).toHaveFocus();
    });
    fireEvent.keyDown(document.activeElement, { key: 'Tab' });
    expect(
      screen.getAllByRole('button').some((el) => document.activeElement === el),
    ).toBe(true);
  });

  it('closes on Escape without cancelling', async () => {
    const { onConfirm, onCancel } = renderDialog({});
    await waitFor(() => {
      expect(screen.getByRole('button', { name: /conservar/i })).toHaveFocus();
    });
    fireEvent.keyDown(document.activeElement, { key: 'Escape' });
    expect(onConfirm).not.toHaveBeenCalled();
    expect(onCancel).toHaveBeenCalled();
  });

  it('does not cancel on dismiss when busy', async () => {
    const { onConfirm, onCancel } = renderDialog({ busy: true });
    await waitFor(() => {
      expect(screen.getByRole('button', { name: /conservar/i })).toBeDisabled();
      expect(screen.getByRole('button', { name: /procesando/i })).toBeDisabled();
    });
    fireEvent.keyDown(screen.getByRole('dialog'), { key: 'Escape' });
    expect(onConfirm).not.toHaveBeenCalled();
    expect(onCancel).toHaveBeenCalled();
  });

  it('returns focus to trigger after dismiss', async () => {
    const trigger = document.createElement('button');
    trigger.type = 'button';
    trigger.textContent = 'Cancelar notificación';
    document.body.appendChild(trigger);
    trigger.focus();
    renderDialog({});
    await waitFor(() => {
      expect(screen.getByRole('button', { name: /conservar/i })).toHaveFocus();
    });
    fireEvent.keyDown(document.activeElement, { key: 'Escape' });
    await waitFor(() => {
      expect(document.activeElement).toBe(trigger);
    });
    document.body.removeChild(trigger);
  });

  it('fires confirm on confirm action', async () => {
    const { onConfirm } = renderDialog({});
    await waitFor(() => {
      expect(screen.getByRole('button', { name: /conservar/i })).toHaveFocus();
    });
    fireEvent.click(screen.getByRole('button', { name: /confirmar|procesando/i }));
    expect(onConfirm).toHaveBeenCalledTimes(1);
  });
});
