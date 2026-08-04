import { ArrowLeft, FileSearch, History, Users } from 'lucide-react'
import type { PropsWithChildren, ReactNode } from 'react'
import { Link, NavLink, useSearchParams } from 'react-router-dom'

interface AdminShellProps extends PropsWithChildren {
  title: string
  description: string
  actions?: ReactNode
}

export function AdminShell({ title, description, actions, children }: AdminShellProps) {
  const [searchParams] = useSearchParams()
  const requestedReturnTo = searchParams.get('returnTo')
  const returnTo = requestedReturnTo?.startsWith('/catalogs/') ? requestedReturnTo : '/'
  const returnParam = `?returnTo=${encodeURIComponent(returnTo)}`
  return <main className="users-screen admin-screen">
    <header className="users-header admin-header">
      <div><p className="eyebrow">Администрирование</p><h1>{title}</h1><p className="muted">{description}</p></div>
      <div className="users-header__actions"><Link className="secondary-button" to={returnTo}><ArrowLeft size={17} />{returnTo === '/' ? 'К каталогам' : 'Вернуться в каталог'}</Link>{actions}</div>
    </header>
    <nav className="admin-tabs" aria-label="Разделы администрирования">
      <NavLink to={`/admin/users${returnParam}`}><Users size={17} />Пользователи</NavLink>
      <NavLink to={`/admin/openapi-sources${returnParam}`}><FileSearch size={17} />Источники OpenAPI</NavLink>
      <NavLink to={`/admin/openapi-collections${returnParam}`}><History size={17} />Журнал сборов</NavLink>
    </nav>
    {children}
  </main>
}
