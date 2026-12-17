// One-time: create the gist this laptop will write to, and save its id locally.
import { collect } from './stats.mjs'
import { createGist, ghToken, readConfig, writeConfig, rawUrl, CONFIG_PATH } from './gist.mjs'

const existing = await readConfig()
if (existing?.gistId) {
  console.log('Already set up.')
  console.log('  gist id  :', existing.gistId)
  console.log('  raw url  :', rawUrl(existing.owner, existing.gistId))
  console.log('\nDelete', CONFIG_PATH, 'if you want a fresh one.')
  process.exit(0)
}

const token = await ghToken()
const first = await collect()
const { id, owner, htmlUrl } = await createGist(token, first)
await writeConfig({ gistId: id, owner, createdAt: new Date().toISOString() })

console.log('lapshow is set up.\n')
console.log('  gist id  :', id)
console.log('  gist page:', htmlUrl)
console.log('  raw url  :', rawUrl(owner, id))
console.log('\nPaste the gist id into the phone app, then run: npm start')
