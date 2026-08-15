import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { tokenizeYamlLine } from '../lib/yamlHighlight'
import type { ServiceSource } from '../types/api'
import { YamlCodeViewer } from './YamlCodeViewer'

const content = `spring:
  endpoint: \${BROKER_URL} # original comment
  enabled: true
  attempts: 3
`

const source: ServiceSource = {
  serviceId: 'orders-service',
  relativeFilePath: 'orders-service/config.yaml',
  language: 'yaml',
  content,
  sizeBytes: new TextEncoder().encode(content).length,
  lineCount: 5,
  redacted: true,
}

describe('YamlCodeViewer', () => {
  it('renders the original YAML with line numbers and semantic highlighting', () => {
    render(<YamlCodeViewer source={source} />)

    expect(screen.getByText('orders-service/config.yaml')).toBeInTheDocument()
    expect(screen.getByText('${BROKER_URL}')).toHaveClass('yaml-token--placeholder')
    expect(screen.getByText('# original comment')).toHaveClass('yaml-token--comment')
    expect(screen.getByText('true')).toHaveClass('yaml-token--boolean')
    expect(screen.getAllByText('3').find((element) => element.classList.contains('yaml-token--number')))
      .toBeInTheDocument()
    expect(screen.getByLabelText('Исходный YAML orders-service/config.yaml')).toHaveTextContent('spring:')
  })

  it('copies the untouched source text', async () => {
    const user = userEvent.setup()
    const writeText = vi.spyOn(navigator.clipboard, 'writeText')
    render(<YamlCodeViewer source={source} />)

    await user.click(screen.getByRole('button', { name: 'Копировать' }))

    expect(writeText).toHaveBeenCalledWith(content)
    expect(screen.getByRole('button', { name: 'Скопировано' })).toBeInTheDocument()
  })

  it('does not treat a hash inside a quoted value as a comment', () => {
    const tokens = tokenizeYamlLine('password: "abc#123" # note')

    expect(tokens).toContainEqual({ kind: 'string', value: '"abc#123"' })
    expect(tokens.at(-1)).toEqual({ kind: 'comment', value: '# note' })
  })
})
