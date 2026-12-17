// The agent: read the laptop's vitals, push them to the gist, repeat — and in
// between, check whether the phone has left a command to carry out.
// Nothing listens on a port, so there is nothing to expose or forward.
import { collect } from './stats.mjs'
import { ghToken, pushStatus, readConfig, readGistFile, clearGistFile, rawUrl } from './gist.mjs'
import { COMMAND_FILE, execute, parseCommand } from './commands.mjs'

const PUSH_MS = Number(process.env.LAPSHOW_INTERVAL_MS || 60_000)
const POLL_MS = Number(process.env.LAPSHOW_POLL_MS || 10_000)
const once = process.argv.includes('--once')

const cfg = await readConfig()
if (!cfg?.gistId) {
  console.error('Not set up yet. Run: npm run setup')
  process.exit(1)
}

const token = await ghToken()
console.log(`lapshow agent -> ${rawUrl(cfg.owner, cfg.gistId)}`)
console.log(once ? 'single push' : `pushing every ${PUSH_MS / 1000}s, listening every ${POLL_MS / 1000}s`)

let lastCommand = null // the outcome of the most recent command, echoed in every reading
let handledId = null // so one command is never carried out twice
let failures = 0

const stamp = () => new Date().toLocaleTimeString()

async function push() {
  const payload = await collect()
  if (lastCommand) payload.lastCommand = lastCommand
  await pushStatus(token, cfg.gistId, payload)
  return payload
}

async function pushTick() {
  try {
    const p = await push()
    failures = 0
    const b = p.battery
    console.log(
      `${stamp()}  cpu ${p.cpu.loadPct ?? '?'}%  ` +
        `ram ${p.memory.usedGb ?? '?'}/${p.memory.totalGb ?? '?'}GB  ` +
        `batt ${b ? `${b.pct}%${b.onAc ? ' (ac)' : ''}` : 'n/a'}  ` +
        `temp ${p.cpu.tempC ?? 'n/a'}`,
    )
  } catch (e) {
    failures++
    console.error(`${stamp()}  push failed (${failures}): ${e.message}`)
    if (failures > 3) await new Promise((r) => setTimeout(r, Math.min(failures * 15_000, 300_000)))
  }
}

async function commandTick() {
  try {
    const raw = await readGistFile(token, cfg.gistId, COMMAND_FILE)
    const cmd = parseCommand(raw)
    if (!cmd || cmd.id === handledId) return

    handledId = cmd.id
    console.log(`${stamp()}  command: ${cmd.action} ${cmd.name ?? ''} (${cmd.pid ?? '-'})`)
    lastCommand = await execute(cmd)
    console.log(`${stamp()}  -> ${lastCommand.ok ? 'done' : 'refused'}: ${lastCommand.message}`)

    // Report straight away rather than making the phone wait for the next push,
    // then clear the slot so a restart doesn't replay it.
    await push()
    await clearGistFile(token, cfg.gistId, COMMAND_FILE)
  } catch (e) {
    console.error(`${stamp()}  command check failed: ${e.message}`)
  }
}

await pushTick()
if (!once) {
  setInterval(pushTick, PUSH_MS)
  setInterval(commandTick, POLL_MS)
}
