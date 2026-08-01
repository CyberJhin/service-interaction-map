import {
  Boxes,
  ChevronLeft,
  GitBranch,
  Map,
  PanelsTopLeft,
  Upload,
  History,
  LogOut,
  Shield,
  KeyRound,
  UserRound,
} from 'lucide-react'
import type { PropsWithChildren, ReactNode } from 'react'
import { NavLink, useLocation, useNavigate } from 'react-router-dom'
import { useQuery } from '@tanstack/react-query'
import { api } from '../lib/api'
import { useAuth } from '../auth/authState'
import { useUiStore } from '../state/ui'

interface AppShellProps extends PropsWithChildren {
  catalogId: string
  title: string
  actions?: ReactNode
  context?: ReactNode
  onBeforeNavigate?: () => boolean
}

export function AppShell({ catalogId, title, actions, context, onBeforeNavigate, children }: AppShellProps) {
  const navigate = useNavigate()
  const location = useLocation()
  const { session, logout } = useAuth()
  const collapsed = useUiStore((state) => state.sidebarCollapsed)
  const toggleSidebar = useUiStore((state) => state.toggleSidebar)
  const { data: status } = useQuery({
    queryKey: ['catalog-status', catalogId],
    queryFn: () => api.status(catalogId),
  })

  const items = [
    { to: `/catalogs/${catalogId}/map`, label: 'Карта', icon: Map },
    { to: `/catalogs/${catalogId}/services`, label: 'Сервисы', icon: Boxes },
    { to: `/catalogs/${catalogId}/saved-maps`, label: 'Сохранённые карты', icon: PanelsTopLeft },
    { to: `/catalogs/${catalogId}/revisions`, label: 'Ревизии', icon: History },
    ...(status?.role === 'OWNER' && session?.user?.id !== 'local-development'
      ? [{ to: `/catalogs/${catalogId}/access`, label: 'Доступ', icon: KeyRound }]
      : []),
  ]
  const returnTo = `${location.pathname}${location.search}`

  return (
    <div className={`app-shell ${collapsed ? 'app-shell--collapsed' : ''}`}>
      <header className="app-header">
        <button className="brand" onClick={() => {
          if (onBeforeNavigate?.() !== false) navigate('/')
        }} aria-label="К списку каталогов">
          <span className="brand__mark"><GitBranch size={20} /></span>
          <span className="brand__text">
            <strong>Service Interaction Map</strong>
            <small>{status?.name ?? 'Каталог сервисов'}</small>
          </span>
        </button>
        <div className="app-header__context">
          {context ?? (
            <>
              <span className={`status-dot status-dot--${status?.status.toLowerCase() ?? 'loading'}`} />
              <span>{status?.status === 'READY' ? 'Каталог готов' : 'Загрузка состояния'}</span>
            </>
          )}
        </div>
        <div className="app-header__actions">
          {actions}
          {session?.user && <div className="account-controls">
            {session.user.role === 'ADMIN' && session.user.id !== 'local-development' && <NavLink className="icon-button" to={`/users?returnTo=${encodeURIComponent(returnTo)}`} title="Пользователи"><Shield size={17} /></NavLink>}
            <span className="account-chip"><UserRound size={16} /><span><strong>{session.user.displayName}</strong><small>@{session.user.username}</small></span></span>
            {session.user.id !== 'local-development' && <button className="icon-button" title="Выйти" onClick={() => {
              if (onBeforeNavigate?.() === false) return
              void logout().then(() => navigate('/login', { replace: true }))
            }}><LogOut size={17} /></button>}
          </div>}
        </div>
      </header>

      <aside className="sidebar">
        <nav aria-label="Основная навигация">
          {items.map(({ to, label, icon: Icon }) => (
            <NavLink key={to} to={to} onClick={(event) => {
              if (onBeforeNavigate?.() === false) event.preventDefault()
            }} className={({ isActive }) => `nav-item ${isActive ? 'is-active' : ''}`}>
              <Icon size={19} />
              <span>{label}</span>
            </NavLink>
          ))}
        </nav>
        <div className="sidebar__footer">
          <button className="nav-item" onClick={() => {
            if (onBeforeNavigate?.() !== false) navigate('/catalogs/new')
          }}>
            <Upload size={19} />
            <span>Новый каталог</span>
          </button>
          <button className="nav-item" onClick={toggleSidebar} aria-label={collapsed ? 'Развернуть меню' : 'Свернуть меню'}>
            <ChevronLeft size={19} className={collapsed ? 'rotate-180' : ''} />
            <span>Свернуть</span>
          </button>
        </div>
      </aside>

      <main className="main-area">
        <div className="page-titlebar">
          <div>
            <p className="eyebrow">Обзор каталога</p>
            <h1>{title}</h1>
          </div>
        </div>
        {children}
      </main>
    </div>
  )
}
