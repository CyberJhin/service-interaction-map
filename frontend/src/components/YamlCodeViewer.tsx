import { Check, Copy, FileCode2 } from 'lucide-react'
import { useEffect, useMemo, useState } from 'react'
import { tokenizeYamlLine } from '../lib/yamlHighlight'
import type { ServiceSource } from '../types/api'

interface YamlCodeViewerProps {
  source: ServiceSource
}

export function YamlCodeViewer({ source }: YamlCodeViewerProps) {
  const [copied, setCopied] = useState(false)
  const lines = useMemo(() => source.content.split('\n'), [source.content])

  useEffect(() => {
    if (!copied) return
    const timeout = window.setTimeout(() => setCopied(false), 1_800)
    return () => window.clearTimeout(timeout)
  }, [copied])

  const copySource = async () => {
    await navigator.clipboard.writeText(source.content)
    setCopied(true)
  }

  return (
    <section className="yaml-viewer" aria-label={`Исходный YAML ${source.relativeFilePath}`}>
      <header className="yaml-viewer__header">
        <div className="yaml-viewer__file">
          <span><FileCode2 size={17} /></span>
          <div>
            <strong>{source.relativeFilePath.split('/').at(-1)}</strong>
            <small title={source.relativeFilePath}>{source.relativeFilePath}</small>
          </div>
        </div>
        <div className="yaml-viewer__meta">
          <span>{source.lineCount} строк</span>
          <span>{formatBytes(source.sizeBytes)}</span>
          <button className="secondary-button yaml-viewer__copy" type="button" onClick={copySource}>
            {copied ? <Check size={15} /> : <Copy size={15} />}
            {copied ? 'Скопировано' : 'Копировать'}
          </button>
        </div>
      </header>
      {source.redacted && (
        <div className="yaml-viewer__redaction" role="status">
          Секреты скрыты. Значения паролей, токенов, ключей и credentials заменены перед сохранением архива.
        </div>
      )}
      <pre className="yaml-code" tabIndex={0}>
        <code>
          {lines.map((line, index) => (
            <span className="yaml-code__line" key={index}>
              <span className="yaml-code__number" aria-hidden="true">{index + 1}</span>
              <span className="yaml-code__content">
                {tokenizeYamlLine(line).map((token, tokenIndex) => (
                  <span
                    className={token.kind ? `yaml-token yaml-token--${token.kind}` : undefined}
                    key={`${index}-${tokenIndex}`}
                  >
                    {token.value}
                  </span>
                ))}
                {'\n'}
              </span>
            </span>
          ))}
        </code>
      </pre>
    </section>
  )
}

function formatBytes(size: number): string {
  if (size < 1024) return `${size} Б`
  if (size < 1024 * 1024) return `${(size / 1024).toFixed(1)} КБ`
  return `${(size / 1024 / 1024).toFixed(1)} МБ`
}
