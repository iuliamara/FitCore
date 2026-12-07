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

test('Stripe settings are off by default and credentials reach only the backend and optional listener runtimes', () => {
  const defaults = renderCompose()
  assert.equal(defaults.services.backend.environment.FITCORE_STRIPE_ENABLED, 'false')
  assert.equal(defaults.services.backend.environment.FITCORE_STRIPE_SECRET_KEY, '')
  assert.equal(defaults.services.backend.environment.FITCORE_STRIPE_WEBHOOK_SECRET, '')
  assert.equal(defaults.services['stripe-cli'], undefined)

  const key = 'sk_test_SyntheticComposeProbe'
  const account = 'acct_SyntheticComposeProbe'
  const legacyKey = 'sk_test_SyntheticLegacyProbe'
  const signingSecret = 'whsec_SyntheticComposeProbe'
  const { backend, frontend, 'stripe-cli': listener } = renderCompose({
    COMPOSE_PROFILES: 'stripe-webhooks',
    FITCORE_STRIPE_ENABLED: 'true',
    FITCORE_STRIPE_SECRET_KEY: key,
    FITCORE_STRIPE_ACCOUNT_ID: account,
    FITCORE_STRIPE_WEBHOOK_SECRET: signingSecret,
    STRIPE_SECRET_KEY: legacyKey,
  }).services

  assert.equal(backend.environment.FITCORE_STRIPE_ENABLED, 'true')
  assert.equal(backend.environment.FITCORE_STRIPE_SECRET_KEY, key)
  assert.equal(backend.environment.FITCORE_STRIPE_ACCOUNT_ID, account)
  assert.equal(backend.environment.FITCORE_STRIPE_WEBHOOK_SECRET, signingSecret)
  assert.equal(backend.environment.STRIPE_SECRET_KEY, undefined)
  assert.ok(!JSON.stringify(backend.build).includes(key))
  assert.ok(!JSON.stringify(backend.build).includes(account))
  assert.ok(!JSON.stringify(backend.build).includes(signingSecret))
  assert.equal(listener.environment.STRIPE_API_KEY, key)
  assert.ok(!JSON.stringify(listener).includes(signingSecret))
  assert.deepEqual(listener.command, ['listen', '--latest', '--events', 'checkout.session.completed,invoice.paid', '--forward-to',
    'http://backend:8081/api/billing/webhooks/stripe'])
  assert.equal(listener.ports, undefined)
  assert.ok(!JSON.stringify(frontend).match(/STRIPE_|SyntheticComposeProbe|SyntheticLegacyProbe/))
})
