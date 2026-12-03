import { test } from 'node:test'
import assert from 'node:assert/strict'
import { mkdtemp, writeFile, readdir, readFile } from 'node:fs/promises'
import { tmpdir } from 'node:os'
import path from 'node:path'
import { build } from 'vite'
import config from '../../vite.config.js'

test('frontend builds expose neither private dotenv nor inherited credentials', async () => {
  const directory = await mkdtemp(path.join(tmpdir(), 'fitcore-frontend-env-'))
  const marker = 'SYNTHETIC_PRIVATE_ENV_SENTINEL_071'
  const names = ['FITCORE_STRIPE_SECRET_KEY', 'FITCORE_DEMO_PASSWORD', 'STRIPE_API_KEY', 'VITE_INHERITED_SECRET']
  const previous = Object.fromEntries(names.map(name => [name, process.env[name]]))
  try {
    for (const name of names) process.env[name] = marker
    await writeFile(path.join(directory, '.env'), 'VITE_FILE_SECRET=' + marker)
    await writeFile(path.join(directory, 'index.html'), '<script type="module" src="/entry.js"></script>')
    await writeFile(path.join(directory, 'entry.js'), 'console.log(JSON.stringify(import.meta.env))')
    await build({ ...config, configFile: false, root: directory, logLevel: 'silent', build: { outDir: path.join(directory, 'output') } })
    const files = await readdir(path.join(directory, 'output', 'assets'))
    assert.ok(files.some(file => file.endsWith('.js')))
    for (const file of files) {
      const contents = await readFile(path.join(directory, 'output', 'assets', file), 'utf8')
      assert.equal(contents.includes(marker), false, 'Private configuration entered a bundle')
      for (const name of [...names, 'VITE_FILE_SECRET']) assert.equal(contents.includes(name), false, 'Private variable name entered a bundle')
    }
    assert.equal(config.server.proxy['^/api(?:/|$)'], 'http://127.0.0.1:8081')
  } finally {
    for (const name of names) {
      if (previous[name] === undefined) delete process.env[name]
      else process.env[name] = previous[name]
    }
  }
})
