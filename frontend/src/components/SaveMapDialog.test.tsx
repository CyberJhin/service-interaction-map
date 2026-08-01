import { fireEvent, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { SaveMapDialog } from './SaveMapDialog'

describe('SaveMapDialog', () => {
  it('requires a name and returns normalized form values', async () => {
    const user = userEvent.setup()
    const submit = vi.fn()
    render(
      <SaveMapDialog
        open
        title="Сохранить карту"
        onClose={vi.fn()}
        onSubmit={submit}
      />,
    )

    const save = screen.getByRole('button', { name: 'Сохранить' })
    expect(save).toBeDisabled()
    await user.type(screen.getByLabelText('Название'), '  Платёжный контур  ')
    await user.type(screen.getByLabelText(/Описание/), '  Для анализа  ')
    await user.click(save)

    expect(submit).toHaveBeenCalledWith('Платёжный контур', 'Для анализа', 'PRIVATE')
  })

  it('allows a new map to be shared with catalog members', async () => {
    const user = userEvent.setup()
    const submit = vi.fn()
    render(<SaveMapDialog open allowVisibility title="Сохранить карту" initialName="Общая схема" onClose={vi.fn()} onSubmit={submit} />)

    await user.click(screen.getByLabelText(/Общая/))
    await user.click(screen.getByRole('button', { name: 'Сохранить' }))

    expect(submit).toHaveBeenCalledWith('Общая схема', '', 'SHARED')
  })

  it('prefills a copy and blocks closing while saving', async () => {
    const user = userEvent.setup()
    const close = vi.fn()
    render(
      <SaveMapDialog
        open
        title="Сохранить как"
        initialName="Карта — копия"
        initialDescription="Описание"
        pending
        onClose={close}
        onSubmit={vi.fn()}
      />,
    )

    expect(screen.getByLabelText('Название')).toHaveValue('Карта — копия')
    expect(screen.getByLabelText(/Описание/)).toHaveValue('Описание')
    await user.click(screen.getByRole('button', { name: 'Закрыть' }))
    expect(close).not.toHaveBeenCalled()
  })

  it('exposes an accessible modal and closes with Escape', async () => {
    const user = userEvent.setup()
    const close = vi.fn()
    render(
      <SaveMapDialog
        open
        title="Сохранить карту"
        onClose={close}
        onSubmit={vi.fn()}
      />,
    )

    expect(screen.getByRole('dialog', { name: 'Сохранить карту' })).toHaveAttribute('aria-modal', 'true')
    await user.keyboard('{Escape}')
    expect(close).toHaveBeenCalledOnce()
  })

  it('keeps keyboard focus inside the dialog', () => {
    render(
      <SaveMapDialog
        open
        title="Сохранить карту"
        initialName="Карта"
        onClose={vi.fn()}
        onSubmit={vi.fn()}
      />,
    )

    const close = screen.getByRole('button', { name: 'Закрыть' })
    const save = screen.getByRole('button', { name: 'Сохранить' })
    save.focus()
    fireEvent.keyDown(save, { key: 'Tab' })
    expect(close).toHaveFocus()
  })
})
