export interface YamlToken {
  kind?: 'key' | 'comment' | 'string' | 'number' | 'boolean' | 'null' | 'placeholder' | 'anchor'
  value: string
}

export function tokenizeYamlLine(line: string): YamlToken[] {
  const commentIndex = findCommentStart(line)
  const code = commentIndex >= 0 ? line.slice(0, commentIndex) : line
  const comment = commentIndex >= 0 ? line.slice(commentIndex) : ''
  const colonIndex = findMappingColon(code)
  const tokens: YamlToken[] = []

  if (colonIndex >= 0) {
    const keyStart = code.search(/\S/)
    const normalizedKeyStart = keyStart >= 0 && code.slice(keyStart).startsWith('- ')
      ? keyStart + 2
      : keyStart
    if (normalizedKeyStart > 0) tokens.push({ value: code.slice(0, normalizedKeyStart) })
    tokens.push({ kind: 'key', value: code.slice(normalizedKeyStart, colonIndex) })
    tokens.push({ value: ':' })
    tokens.push(...tokenizeScalar(code.slice(colonIndex + 1)))
  } else {
    tokens.push(...tokenizeScalar(code))
  }
  if (comment) tokens.push({ kind: 'comment', value: comment })
  return tokens.length ? tokens : [{ value: '' }]
}

function tokenizeScalar(value: string): YamlToken[] {
  const tokens: YamlToken[] = []
  const pattern = /(\$\{[^}\r\n]+\}|"(?:\\.|[^"\\])*"|'(?:''|[^'])*'|(?:^|(?<=\s))[&*!][\w.-]+|\b(?:true|false|yes|no|on|off)\b|\b(?:null|~)\b|(?<![\w.-])-?\d+(?:\.\d+)?(?:[eE][+-]?\d+)?(?![\w.-]))/gi
  let offset = 0
  for (const match of value.matchAll(pattern)) {
    const index = match.index ?? 0
    if (index > offset) tokens.push({ value: value.slice(offset, index) })
    const token = match[0]
    tokens.push({ kind: scalarKind(token.trim()), value: token })
    offset = index + token.length
  }
  if (offset < value.length) tokens.push({ value: value.slice(offset) })
  return tokens
}

function scalarKind(value: string): YamlToken['kind'] {
  if (value.startsWith('${')) return 'placeholder'
  if (value.startsWith('"') || value.startsWith("'")) return 'string'
  if (/^[&*!]/.test(value)) return 'anchor'
  if (/^(true|false|yes|no|on|off)$/i.test(value)) return 'boolean'
  if (/^(null|~)$/i.test(value)) return 'null'
  return 'number'
}

function findCommentStart(line: string): number {
  let quote: '"' | "'" | null = null
  for (let index = 0; index < line.length; index += 1) {
    const character = line[index]
    if (quote === '"' && character === '\\') {
      index++
      continue
    }
    if (character === '"' || character === "'") {
      if (quote === character) quote = null
      else if (!quote) quote = character
      continue
    }
    if (character === '#' && !quote && (index === 0 || /\s/.test(line[index - 1]))) return index
  }
  return -1
}

function findMappingColon(line: string): number {
  let quote: '"' | "'" | null = null
  let bracketDepth = 0
  for (let index = 0; index < line.length; index += 1) {
    const character = line[index]
    if (quote === '"' && character === '\\') {
      index++
      continue
    }
    if (character === '"' || character === "'") {
      if (quote === character) quote = null
      else if (!quote) quote = character
      continue
    }
    if (quote) continue
    if (character === '[' || character === '{') bracketDepth++
    if (character === ']' || character === '}') bracketDepth--
    if (character === ':' && bracketDepth === 0 && (index === line.length - 1 || /\s/.test(line[index + 1]))) {
      return index
    }
  }
  return -1
}
