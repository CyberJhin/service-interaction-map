import { spawn } from 'node:child_process'
import { fileURLToPath } from 'node:url'
import path from 'node:path'

const directory = path.dirname(fileURLToPath(import.meta.url))
const repository = path.resolve(directory, '../..')
const wrapper = path.join(repository, process.platform === 'win32' ? 'gradlew.bat' : 'gradlew')
const command = process.platform === 'win32' ? 'cmd.exe' : wrapper
const args =
  process.platform === 'win32'
    ? ['/d', '/s', '/c', `${wrapper} :backend:bootRun`]
    : [':backend:bootRun']
const child = spawn(
  command,
  args,
  {
    cwd: repository,
    stdio: 'inherit',
    env: {
      ...process.env,
      SERVER_PORT: '18080',
      SPRING_PROFILES_ACTIVE: 'test',
      SERVICE_MAP_DATA_DIR: path.join(repository, 'backend', 'build', 'e2e-data'),
      SERVICE_MAP_CORS_ALLOWED_ORIGINS: 'http://127.0.0.1:5173',
    },
    windowsHide: true,
  },
)

const stop = () => child.kill()
process.on('SIGINT', stop)
process.on('SIGTERM', stop)
child.on('exit', (code) => process.exit(code ?? 0))
