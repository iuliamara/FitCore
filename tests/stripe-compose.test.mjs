import assert from 'node:assert/strict'
import { execFileSync } from 'node:child_process'
import { env } from 'node:process'
import { test } from 'node:test'
import { fileURLToPath } from 'node:url'

const root = fileURLToPath(new URL('../', import.meta.url))
const inherited = Object.fromEntries(['PATH', 'SystemRoot', 'USERPROFILE', 'HOME', 'TEMP', 'TMP',
  'ProgramFiles', 'ProgramData', 'APPDATA', 'LOCALAPPDATA', 'DOCKER_CONFIG']
  .filter(name => env[name] !== undefined).map(name => [name, env[name]]))

function renderCompose(settings = {}) {
  return JSON.parse(execFileSync('docker', ['compose', '--env-file', '.env.example', 'config', '--format', 'json'], {
    cwd: root,
    encoding: 'utf8',
    env: { ...inherited, ...settings },
  }))
}

test('Stripe settings are off by default and test credentials reach only the backend runtime', () => {
  const defaults = renderCompose()
  assert.equal(defaults.services.backend.environment.FITCORE_STRIPE_ENABLED, 'false')
  assert.equal(defaults.services.backend.environment.FITCORE_STRIPE_SECRET_KEY, '')

  const key = 'sk_test_SyntheticComposeProbe'
  const account = 'acct_SyntheticComposeProbe'
  const legacyKey = 'sk_test_SyntheticLegacyProbe'
  const { backend, frontend } = renderCompose({
    FITCORE_STRIPE_ENABLED: 'true',
    FITCORE_STRIPE_SECRET_KEY: key,
    FITCORE_STRIPE_ACCOUNT_ID: account,
    STRIPE_SECRET_KEY: legacyKey,
  }).services

  assert.equal(backend.environment.FITCORE_STRIPE_ENABLED, 'true')
  assert.equal(backend.environment.FITCORE_STRIPE_SECRET_KEY, key)
  assert.equal(backend.environment.FITCORE_STRIPE_ACCOUNT_ID, account)
  assert.equal(backend.environment.STRIPE_SECRET_KEY, undefined)
  assert.ok(!JSON.stringify(backend.build).includes(key))
  assert.ok(!JSON.stringify(backend.build).includes(account))
  assert.ok(!JSON.stringify(frontend).match(/STRIPE_|SyntheticComposeProbe|SyntheticLegacyProbe/))
})
