// Commands travel the other way: the phone writes command.json into the gist,
// the agent picks it up, acts, and reports the outcome back in status.json.
//
// The only thing it will do is end a process, and even that is fenced: Windows
// keeps a handful of processes alive for the session, and killing one of those
// takes the machine down with it.
import { execFile } from 'node:child_process'
import { promisify } from 'node:util'

import { setFanMode } from './hardware.mjs'

const run = promisify(execFile)

/** Ending any of these bluescreens Windows or logs the session out. Never touch them. */
const PROTECTED = new Set([
  'system', 'system idle process', 'registry', 'memory compression',
  'smss.exe', 'csrss.exe', 'wininit.exe', 'winlogon.exe', 'services.exe',
  'lsass.exe', 'lsaiso.exe', 'svchost.exe', 'fontdrvhost.exe', 'dwm.exe',
  'sihost.exe', 'ctfmon.exe', 'explorer.exe', 'audiodg.exe',
  // the agent itself, and the shell it runs under
  'node.exe', 'conhost.exe',
])

const MIN_PID = 100

export function parseCommand(text) {
  if (!text || !text.trim()) return null
  try {
    const c = JSON.parse(text)
    return c && c.id ? c : null
  } catch {
    return null
  }
}

/**
 * Carry out one command. Always resolves — a refusal is a result, not a crash.
 * @returns {{id: string, ok: boolean, message: string, at: string}}
 */
export async function execute(cmd) {
  const done = (ok, message) => ({ id: cmd.id, ok, message, at: new Date().toISOString() })

  // The caller pushes a freshly collected reading straight after every command,
  // so "refresh" needs nothing here beyond saying yes.
  if (cmd.action === 'refresh') return done(true, 'Refreshed')

  if (cmd.action === 'fan') {
    try {
      const mode = await setFanMode(String(cmd.mode || ''))
      return done(true, mode === 'max' ? 'Fans on max' : 'Fans back to auto')
    } catch (e) {
      return done(false, e.message)
    }
  }

  if (cmd.action === 'lock') {
    try {
      // Windows locks a session on request but will never unlock one without the
      // password, so this is deliberately one-way. There is no "unlock" command.
      await run('rundll32.exe', ['user32.dll,LockWorkStation'])
      return done(true, 'Locked')
    } catch (e) {
      const why = (e.stderr || e.message || '').trim().split('\n')[0]
      return done(false, `Could not lock: ${why}`)
    }
  }

  if (cmd.action !== 'kill') return done(false, `Unknown action "${cmd.action}"`)

  const pid = Number(cmd.pid)
  const name = String(cmd.name || '').toLowerCase()

  if (!Number.isInteger(pid) || pid < MIN_PID) return done(false, `Refused: pid ${cmd.pid} is out of range`)
  if (PROTECTED.has(name)) return done(false, `Refused: ${cmd.name} keeps Windows running`)

  // Confirm the pid still belongs to the process the phone was looking at, so a
  // recycled pid can't send the kill somewhere unintended.
  let actual
  try {
    const { stdout } = await run('tasklist', ['/fi', `PID eq ${pid}`, '/fo', 'csv', '/nh'])
    const first = (stdout.trim().split('\n')[0] || '').trim()
    // tasklist answers a miss with prose ("INFO: No tasks are running..."), not CSV,
    // so anything that isn't a quoted row means the process has already gone.
    actual = first.startsWith('"') ? first.slice(1).split('","')[0].toLowerCase() : null
  } catch (e) {
    return done(false, `Could not look up pid ${pid}: ${e.message}`)
  }

  if (!actual) return done(false, `${cmd.name || `pid ${pid}`} is already gone`)
  if (PROTECTED.has(actual)) return done(false, `Refused: ${actual} keeps Windows running`)
  if (name && actual !== name) return done(false, `pid ${pid} is now ${actual}, not ${cmd.name}`)

  try {
    await run('taskkill', ['/pid', String(pid), '/t', '/f'])
    return done(true, `Ended ${actual} (${pid})`)
  } catch (e) {
    const why = (e.stderr || e.message || '').trim().split('\n')[0]
    return done(false, `Could not end ${actual} (${pid}): ${why}`)
  }
}

export const COMMAND_FILE = 'command.json'
