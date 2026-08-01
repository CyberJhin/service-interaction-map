import { useMutation } from '@tanstack/react-query'
import { ArrowLeft, ArrowRight, FileArchive, GitBranch, ShieldCheck, UploadCloud } from 'lucide-react'
import { useRef, useState, type DragEvent } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { api, ApiError } from '../lib/api'

export function UploadPage() {
  const navigate = useNavigate()
  const inputRef = useRef<HTMLInputElement>(null)
  const [file, setFile] = useState<File | null>(null)
  const [name, setName] = useState('')
  const [dragging, setDragging] = useState(false)

  const mutation = useMutation({
    mutationFn: async () => {
      if (!file) throw new Error('Выберите ZIP-архив')
      const imported = await api.importCatalog(file, name)
      const services = await api.services(imported.catalogId)
      const root = services.find((service) => service.resolved)?.id
      if (!root) throw new Error('В каталоге нет доступных сервисов')
      return { catalogId: imported.catalogId, root }
    },
    onSuccess: ({ catalogId, root }) => {
      localStorage.setItem('lastCatalogId', catalogId)
      navigate(`/catalogs/${catalogId}/map?root=${encodeURIComponent(root)}&depth=1&direction=BOTH&protocols=REST,KAFKA,RABBITMQ,MESSAGING&layout=RADIAL`)
    },
  })

  const acceptFile = (candidate?: File) => {
    if (!candidate) return
    if (!candidate.name.toLowerCase().endsWith('.zip')) {
      setFile(null)
      return
    }
    setFile(candidate)
  }

  const onDrop = (event: DragEvent<HTMLDivElement>) => {
    event.preventDefault()
    setDragging(false)
    acceptFile(event.dataTransfer.files[0])
  }

  return (
    <main className="upload-page">
      <section className="upload-hero">
        <div className="brand brand--static">
          <span className="brand__mark"><GitBranch size={22} /></span>
          <span className="brand__text">
            <strong>Service Interaction Map</strong>
            <small>Архитектура становится видимой</small>
          </span>
        </div>
        <div className="upload-hero__copy">
          <span className="hero-kicker">YAML → карта зависимостей</span>
          <h1>Увидьте взаимодействия сервисов целиком</h1>
          <p>
            Загрузите каталог конфигураций — приложение найдёт REST, Kafka и RabbitMQ
            связи и соберёт читаемую карту без анализа исходного кода.
          </p>
        </div>
        <div className="feature-row">
          <span><ShieldCheck size={18} /> Локальная обработка</span>
          <span><FileArchive size={18} /> ZIP до 200 МБ</span>
          <span><GitBranch size={18} /> Направленный граф</span>
        </div>
      </section>

      <section className="upload-card">
        <Link className="upload-back-link" to="/"><ArrowLeft size={16} />К каталогам</Link>
        <div>
          <p className="eyebrow">Новый каталог</p>
          <h2>Загрузите конфигурации сервисов</h2>
          <p className="muted">В архиве ожидаются директории сервисов с `config.yaml` или `config.yml`.</p>
        </div>

        <div
          className={`dropzone ${dragging ? 'is-dragging' : ''} ${file ? 'has-file' : ''}`}
          onDragOver={(event) => {
            event.preventDefault()
            setDragging(true)
          }}
          onDragLeave={() => setDragging(false)}
          onDrop={onDrop}
          onClick={() => inputRef.current?.click()}
          role="button"
          tabIndex={0}
          onKeyDown={(event) => {
            if (event.key === 'Enter' || event.key === ' ') inputRef.current?.click()
          }}
        >
          <input
            ref={inputRef}
            type="file"
            accept=".zip,application/zip"
            hidden
            onChange={(event) => acceptFile(event.target.files?.[0])}
          />
          <span className="dropzone__icon"><UploadCloud size={28} /></span>
          {file ? (
            <>
              <strong>{file.name}</strong>
              <span>{(file.size / 1024 / 1024).toFixed(2)} МБ · нажмите, чтобы заменить</span>
            </>
          ) : (
            <>
              <strong>Перетащите ZIP сюда</strong>
              <span>или нажмите, чтобы выбрать файл</span>
            </>
          )}
        </div>

        <label className="field">
          <span>Название каталога <em>необязательно</em></span>
          <input value={name} onChange={(event) => setName(event.target.value)} placeholder="Например, Контур кредитования" />
        </label>

        {mutation.error && (
          <div className="error-banner" role="alert">
            {mutation.error instanceof ApiError
              ? `${mutation.error.code ?? 'Ошибка'}: ${mutation.error.message}`
              : mutation.error.message}
          </div>
        )}

        <button
          className="primary-button"
          disabled={!file || mutation.isPending}
          onClick={() => mutation.mutate()}
        >
          {mutation.isPending ? 'Анализируем конфигурации…' : 'Построить карту'}
          {!mutation.isPending && <ArrowRight size={18} />}
        </button>
      </section>
    </main>
  )
}
