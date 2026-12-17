// The agent: read the laptop's vitals, push them to the gist, repeat.
// Nothing listens on a port, so there is nothing to expose or forward.
import { collect } from './stats.mjs'
import { ghToken, pushStatus, readConfig, rawUrl } from './gist.mjs'

const INTERVAL_MS = Number(process.env.LAPSHOW_INTERVAL_MS || 60_000)
const once = process.argv.includes('--once')

const cfg = await readConfig()
if (!cfg?.gistId) {
  console.error('Not set up yet. Run: npm run setup')
  process.exit(1)
}

const token = await ghToken()
console.log(`lapshow agent -> ${rawUrl(cfg.owner, cfg.gistId)}`)
console.log(once ? 'single push' : `pushing every ${Math.round(INTERVAL_MS / 1000)}s`)

let failures = 0

async function tick() {
  try {
    const payload = await collect()
    await pushStatus(token, cfg.gistId, payload)
    failures = 0
    const b = payload.battery
    console.log(
      `${new Date().toLocaleTimeString()}  ` +
        `cpu ${payload.cpu.loadPct ?? '?'}%  ` +
        `ram ${payload.memory.usedGb ?? '?'}/${payload.memory.totalGb ?? '?'}GB  ` +
        `batt ${b ? `${b.pct}%${b.onAc ? ' (ac)' : ''}` : 'n/a'}  ` +
        `temp ${payload.cpu.tempC ?? 'n/a'}`,
    )
  } catch (e) {
    failures++
    console.error(`${new Date().toLocaleTimeString()}  push failed (${failures}): ${e.message}`)
    // Back off so a flaky connection or a rate limit doesn't hammer the API.
    if (failures > 3) await new Promise((r) => setTimeout(r, Math.min(failures * 15_000, 300_000)))
  }
}

await tick()
if (!once) setInterval(tick, INTERVAL_MS)
