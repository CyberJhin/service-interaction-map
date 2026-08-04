import { Navigate } from 'react-router-dom'
import { AdminShell } from '../components/AdminShell'
import { useAuth } from '../auth/authState'

export function OpenApiCollectionsPage() {
  const { session } = useAuth()
  if (session?.user?.role !== 'ADMIN') return <Navigate to="/" replace />
  return <AdminShell title="Журнал сборов" description="История неизменяемых OpenAPI-snapshot для версий каталогов.">
    <section className="content-card"><div className="empty-state"><strong>Сборы ещё не запускались</strong><span>После подключения фонового сборщика здесь появятся прогресс, ошибки и результаты по каждому сервису.</span></div></section>
  </AdminShell>
}
