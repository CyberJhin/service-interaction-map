import {
  Boxes,
  ChevronLeft,
  GitBranch,
  Map,
  PanelsTopLeft,
  Upload,
  History,
} from 'lucide-react'
import type { PropsWithChildren, ReactNode } from 'react'
import { NavLink, useNavigate } from 'react-router-dom'
import { useQuery } from '@tanstack/react-query'
import { api } from '../lib/api'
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
  ]

  return (
    <div className={`app-shell ${collapsed ? 'app-shell--collapsed' : ''}`}>
      <header className="app-header">
        <button className="brand" onClick={() => {
          if (onBeforeNavigate?.() !== false) navigate('/')
        }} aria-label="На экран загрузки">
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
        <div className="app-header__actions">{actions}</div>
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
            if (onBeforeNavigate?.() !== false) navigate('/')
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
