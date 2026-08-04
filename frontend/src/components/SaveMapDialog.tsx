import { LoaderCircle, LockKeyhole, Save, UsersRound, X } from 'lucide-react'
import { useEffect, useId, useRef, useState, type KeyboardEvent as ReactKeyboardEvent } from 'react'
import type { SavedMapVisibility } from '../types/api'

interface SaveMapDialogProps {
  open: boolean
  title: string
  initialName?: string
  initialDescription?: string | null
  pending?: boolean
  error?: string
  hint?: string
  submitLabel?: string
  allowVisibility?: boolean
  initialVisibility?: SavedMapVisibility
  onClose: () => void
  onSubmit: (name: string, description: string, visibility: SavedMapVisibility) => void
}

export function SaveMapDialog({
  open,
  title,
  initialName = '',
  initialDescription = '',
  pending,
  error,
  hint = 'Сохранятся состав графа, фильтры, раскрытые и скрытые сервисы.',
  submitLabel = 'Сохранить',
  allowVisibility = false,
  initialVisibility = 'PRIVATE',
  onClose,
  onSubmit,
}: SaveMapDialogProps) {
  const [name, setName] = useState(initialName)
  const [description, setDescription] = useState(initialDescription ?? '')
  const [visibility, setVisibility] = useState<SavedMapVisibility>(initialVisibility)
  const dialogRef = useRef<HTMLFormElement>(null)
  const closeButtonRef = useRef<HTMLButtonElement>(null)
  const submitButtonRef = useRef<HTMLButtonElement>(null)
  const closeRef = useRef(onClose)
  const pendingRef = useRef(Boolean(pending))
  const titleId = useId()
  const hintId = useId()
  const errorId = useId()
  closeRef.current = onClose
  pendingRef.current = Boolean(pending)

  useEffect(() => {
    if (!open) return
    setName(initialName)
    setDescription(initialDescription ?? '')
    setVisibility(initialVisibility)
  }, [initialDescription, initialName, initialVisibility, open])

  useEffect(() => {
    if (!open) return
    const previouslyFocused = document.activeElement instanceof HTMLElement
      ? document.activeElement
      : null
    return () => {
      if (previouslyFocused?.isConnected) previouslyFocused.focus()
    }
  }, [open])

  const handleDialogKeyDown = (event: ReactKeyboardEvent<HTMLFormElement>) => {
    if (event.key === 'Escape' && !pendingRef.current) {
      event.preventDefault()
      closeRef.current()
    }
  }

  if (!open) return null

  return (
    <div className="modal-backdrop" role="presentation" onMouseDown={(event) => {
      if (event.currentTarget === event.target && !pending) onClose()
    }}>
      <form
        ref={dialogRef}
        className="action-dialog save-map-dialog"
        role="dialog"
        aria-modal="true"
        aria-labelledby={titleId}
        aria-describedby={`${hintId}${error ? ` ${errorId}` : ''}`}
        onKeyDown={handleDialogKeyDown}
        onSubmit={(event) => {
        event.preventDefault()
        if (name.trim() && !pending) onSubmit(name.trim(), description.trim(), visibility)
        }}
      >
        <div className="dialog-title-row">
          <span className="dialog-title-icon"><Save size={20} /></span>
          <div>
            <h2 id={titleId}>{title}</h2>
            <p id={hintId}>{hint}</p>
          </div>
          <button
            ref={closeButtonRef}
            className="icon-button"
            type="button"
            onClick={onClose}
            onKeyDown={(event) => {
              if (event.key === 'Tab' && event.shiftKey) {
                event.preventDefault()
                submitButtonRef.current?.focus()
              }
            }}
            disabled={pending}
            aria-label="Закрыть"
          >
            <X size={18} />
          </button>
        </div>
        <label className="field-label">
          Название
          <input autoFocus maxLength={120} value={name} onChange={(event) => setName(event.target.value)} placeholder="Например, схема оформления заказа" />
        </label>
        {allowVisibility && <fieldset className="visibility-selector">
          <legend>Кто увидит карту</legend>
          <label className={visibility === 'PRIVATE' ? 'is-selected' : ''}>
            <input type="radio" name="visibility" value="PRIVATE" checked={visibility === 'PRIVATE'} onChange={() => setVisibility('PRIVATE')} />
            <LockKeyhole size={18} /><span><strong>Личная</strong><small>Только вы и приглашённые пользователи</small></span>
          </label>
          <label className={visibility === 'SHARED' ? 'is-selected' : ''}>
            <input type="radio" name="visibility" value="SHARED" checked={visibility === 'SHARED'} onChange={() => setVisibility('SHARED')} />
            <UsersRound size={18} /><span><strong>Общая</strong><small>Все участники каталога смогут смотреть</small></span>
          </label>
        </fieldset>}
        <label className="field-label">
          Описание <span>необязательно</span>
          <textarea maxLength={1000} rows={4} value={description} onChange={(event) => setDescription(event.target.value)} placeholder="Для чего нужна эта карта и что на ней показано" />
        </label>
        {error && <div className="error-banner" id={errorId} role="alert">{error}</div>}
        <div className="action-dialog__actions">
          <button className="secondary-button" type="button" onClick={onClose} disabled={pending}>Отмена</button>
          <button
            ref={submitButtonRef}
            className="primary-button primary-button--compact"
            type="submit"
            onKeyDown={(event) => {
              if (event.key === 'Tab' && !event.shiftKey) {
                event.preventDefault()
                closeButtonRef.current?.focus()
              }
            }}
            disabled={!name.trim() || pending}
          >
            {pending ? <LoaderCircle className="spin" size={17} /> : <Save size={17} />}
            {submitLabel}
          </button>
        </div>
      </form>
    </div>
  )
}
