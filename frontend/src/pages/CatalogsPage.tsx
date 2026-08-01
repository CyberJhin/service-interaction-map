import { useQuery } from '@tanstack/react-query'
import { Boxes, FolderGit2, LogOut, Plus, RefreshCw, Shield, UserRound } from 'lucide-react'
import { Link, useNavigate } from 'react-router-dom'
import { useAuth } from '../auth/authState'
import { api } from '../lib/api'
import type { CatalogRole } from '../types/api'

const roleLabels: Record<CatalogRole, string> = {
  VIEWER: 'Просмотр',
  EDITOR: 'Редактор',
  OWNER: 'Владелец',
}

export function CatalogsPage() {
  const navigate = useNavigate()
  const { session, logout } = useAuth()
  const catalogs = useQuery({ queryKey: ['catalogs'], queryFn: api.catalogs })
  return <main className="catalogs-screen">
    <header className="catalogs-header">
      <div className="brand brand--static"><span className="brand__mark"><FolderGit2 size={21} /></span><span className="brand__text"><strong>Service Interaction Map</strong><small>Доступные рабочие каталоги</small></span></div>
      <div className="account-controls">
        {session?.user?.role === 'ADMIN' && session.user.id !== 'local-development' && <Link className="icon-button" to="/users" title="Пользователи"><Shield size={17} /></Link>}
        {session?.user && <span className="account-chip"><UserRound size={16} /><span><strong>{session.user.displayName}</strong><small>@{session.user.username}</small></span></span>}
        {session?.user?.id !== 'local-development' && <button className="icon-button" title="Выйти" onClick={() => void logout().then(() => navigate('/login', { replace: true }))}><LogOut size={17} /></button>}
      </div>
    </header>
    <section className="catalogs-content">
      <div className="catalogs-title"><div><p className="eyebrow">Рабочая область</p><h1>Каталоги сервисов</h1><p className="muted">Здесь отображаются только каталоги, к которым у вас есть доступ.</p></div><Link className="primary-button" to="/catalogs/new"><Plus size={18} />Создать каталог</Link></div>
      {catalogs.isPending && <div className="catalogs-state"><RefreshCw className="spin" />Загружаем каталоги…</div>}
      {catalogs.isError && <div className="error-banner">{catalogs.error.message}</div>}
      {catalogs.data?.length === 0 && <div className="catalogs-empty"><span><Boxes size={26} /></span><h2>Доступных каталогов пока нет</h2><p>Создайте новый каталог или попросите владельца добавить ваш логин.</p><Link className="primary-button" to="/catalogs/new"><Plus size={18} />Создать первый каталог</Link></div>}
      <div className="catalog-grid">
        {catalogs.data?.map((catalog) => <article className="catalog-card" key={catalog.catalogId}>
          <div className="catalog-card__top"><span className="catalog-card__icon"><FolderGit2 size={22} /></span><span className={`catalog-role catalog-role--${catalog.role.toLowerCase()}`}>{roleLabels[catalog.role]}</span></div>
          <div><h2>{catalog.name || 'Каталог без названия'}</h2><small>{catalog.catalogId}</small></div>
          <dl><div><dt>Сервисы</dt><dd>{catalog.summary?.services ?? '—'}</dd></div><div><dt>Связи</dt><dd>{catalog.summary?.relations ?? '—'}</dd></div><div><dt>Ревизия</dt><dd>v{catalog.currentRevisionNumber}</dd></div></dl>
          <div className="catalog-card__footer"><span>Обновлён {new Date(catalog.updatedAt).toLocaleDateString('ru-RU')}</span><Link className="primary-button primary-button--compact" to={`/catalogs/${catalog.catalogId}/map`}>Открыть</Link></div>
        </article>)}
      </div>
    </section>
  </main>
}
