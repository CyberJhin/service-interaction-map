import { LoaderCircle, Save, X } from 'lucide-react'
import { useEffect, useState } from 'react'

interface SaveMapDialogProps {
  open: boolean
  title: string
  initialName?: string
  initialDescription?: string | null
  pending?: boolean
  error?: string
  hint?: string
  submitLabel?: string
  onClose: () => void
  onSubmit: (name: string, description: string) => void
}

export function SaveMapDialog({
  open,
  title,
  initialName = '',
  initialDescription = '',
  pending,
  error,
  hint = 'Сохранятся состав графа, фильтры, раскрытые ветки и положение карты.',
  submitLabel = 'Сохранить',
  onClose,
  onSubmit,
}: SaveMapDialogProps) {
  const [name, setName] = useState(initialName)
  const [description, setDescription] = useState(initialDescription ?? '')

  useEffect(() => {
    if (!open) return
    setName(initialName)
    setDescription(initialDescription ?? '')
  }, [initialDescription, initialName, open])

  if (!open) return null

  return (
    <div className="modal-backdrop" role="presentation" onMouseDown={(event) => {
      if (event.currentTarget === event.target && !pending) onClose()
    }}>
      <form className="action-dialog save-map-dialog" onSubmit={(event) => {
        event.preventDefault()
        if (name.trim() && !pending) onSubmit(name.trim(), description.trim())
      }}>
        <div className="dialog-title-row">
          <span className="dialog-title-icon"><Save size={20} /></span>
          <div>
            <h2>{title}</h2>
            <p>{hint}</p>
          </div>
          <button className="icon-button" type="button" onClick={onClose} disabled={pending} aria-label="Закрыть">
            <X size={18} />
          </button>
        </div>
        <label className="field-label">
          Название
          <input autoFocus maxLength={120} value={name} onChange={(event) => setName(event.target.value)} placeholder="Например, схема оформления заказа" />
        </label>
        <label className="field-label">
          Описание <span>необязательно</span>
          <textarea maxLength={1000} rows={4} value={description} onChange={(event) => setDescription(event.target.value)} placeholder="Для чего нужна эта карта и что на ней показано" />
        </label>
        {error && <div className="error-banner">{error}</div>}
        <div className="action-dialog__actions">
          <button className="secondary-button" type="button" onClick={onClose} disabled={pending}>Отмена</button>
          <button className="primary-button primary-button--compact" type="submit" disabled={!name.trim() || pending}>
            {pending ? <LoaderCircle className="spin" size={17} /> : <Save size={17} />}
            {submitLabel}
          </button>
        </div>
      </form>
    </div>
  )
}
