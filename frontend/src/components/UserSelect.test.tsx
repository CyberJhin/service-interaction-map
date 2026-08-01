import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { UserSelect } from './UserSelect'

describe('UserSelect', () => {
  it('shows display names and returns the selected username', async () => {
    const onChange = vi.fn()
    const user = userEvent.setup()
    render(<UserSelect users={[
      { id: 'user-1', username: 'anna', displayName: 'Анна', role: 'USER', enabled: true, createdAt: '', updatedAt: '' },
      { id: 'user-2', username: 'boris', displayName: 'Борис', role: 'USER', enabled: true, createdAt: '', updatedAt: '' },
    ]} value="" onChange={onChange} />)

    expect(screen.getByRole('option', { name: 'Анна — @anna' })).toBeVisible()
    await user.selectOptions(screen.getByRole('combobox', { name: 'Пользователь' }), 'boris')
    expect(onChange).toHaveBeenCalledWith('boris')
  })
})
