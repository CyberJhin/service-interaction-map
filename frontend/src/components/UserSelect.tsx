import type { LocalUser } from '../types/api'

export function UserSelect({ users, value, onChange, label = 'Пользователь', disabled = false }: {
  users: LocalUser[]
  value: string
  onChange: (username: string) => void
  label?: string
  disabled?: boolean
}) {
  return <label>{label}
    <select required value={value} disabled={disabled} onChange={(event) => onChange(event.target.value)}>
      <option value="">Выберите пользователя</option>
      {users.map((user) => <option key={user.id} value={user.username}>{user.displayName} — @{user.username}</option>)}
    </select>
  </label>
}
