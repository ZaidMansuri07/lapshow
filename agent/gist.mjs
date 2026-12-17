// The "database": a single secret GitHub gist holding one status.json.
// The laptop writes it, the phone reads it. No server, no account beyond the
// GitHub one you already have, no inbound connection to this machine.
import { execFile } from 'node:child_process'
import { readFile, writeFile } from 'node:fs/promises'
import { promisify } from 'node:util'
import { fileURLToPath } from 'node:url'
import path from 'node:path'

const run = promisify(execFile)
const here = path.dirname(fileURLToPath(import.meta.url))
export const CONFIG_PATH = path.join(here, 'config.json')
export const FILE_NAME = 'status.json'

const API = 'https://api.github.com'

/** The gh CLI already holds a token for this machine; we borrow it rather than storing a new one. */
export async function ghToken() {
  for (const opts of [{}, { shell: true }]) {
    try {
      const { stdout } = await run('gh', ['auth', 'token'], opts)
      const token = stdout.trim()
      if (token) return token
    } catch {
      // fall through to the next invocation style
    }
  }
  throw new Error('Could not get a GitHub token. Run "gh auth login" first.')
}

export async function readConfig() {
  try {
    return JSON.parse(await readFile(CONFIG_PATH, 'utf8'))
  } catch {
    return null
  }
}

export async function writeConfig(cfg) {
  await writeFile(CONFIG_PATH, JSON.stringify(cfg, null, 2) + '\n')
}

async function api(token, method, pathname, body) {
  const res = await fetch(API + pathname, {
    method,
    headers: {
      Authorization: `Bearer ${token}`,
      Accept: 'application/vnd.github+json',
      'X-GitHub-Api-Version': '2022-11-28',
      'User-Agent': 'lapshow-agent',
      'Content-Type': 'application/json',
    },
    body: body ? JSON.stringify(body) : undefined,
  })
  const text = await res.text()
  if (!res.ok) throw new Error(`GitHub ${method} ${pathname} -> ${res.status} ${text.slice(0, 300)}`)
  return text ? JSON.parse(text) : null
}

export async function createGist(token, firstPayload) {
  const gist = await api(token, 'POST', '/gists', {
    description: 'lapshow — laptop vitals (written by the lapshow agent)',
    public: false,
    files: { [FILE_NAME]: { content: JSON.stringify(firstPayload, null, 2) } },
  })
  return { id: gist.id, owner: gist.owner?.login ?? null, htmlUrl: gist.html_url }
}

/** Read one file out of the gist. Authenticated, so it is never a stale CDN copy. */
export async function readGistFile(token, gistId, name) {
  const gist = await api(token, 'GET', `/gists/${gistId}`)
  return gist?.files?.[name]?.content ?? null
}

/** Blank a file we have finished with, so the same command isn't picked up twice. */
export async function clearGistFile(token, gistId, name) {
  await api(token, 'PATCH', `/gists/${gistId}`, { files: { [name]: { content: '{}' } } })
}

export async function pushStatus(token, gistId, payload) {
  await api(token, 'PATCH', `/gists/${gistId}`, {
    files: { [FILE_NAME]: { content: JSON.stringify(payload) } },
  })
}

/** The URL the phone reads. No auth needed, but the id is unguessable. */
export function rawUrl(owner, gistId) {
  return `https://gist.githubusercontent.com/${owner}/${gistId}/raw/${FILE_NAME}`
}
