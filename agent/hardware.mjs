// Fans and temperatures, from two sources this laptop actually has.
//
// Everything here is optional and defensive: this module must never be the
// reason the agent stops reporting. A missing DLL, a driver update, a different
// machine - all of it degrades to null rather than throwing.
import { execFile } from 'node:child_process'
import { promisify } from 'node:util'

const run = promisify(execFile)

// The vendor DLL wrapper built in a sibling project. Loaded lazily and once:
// if it fails we stop trying rather than retrying a broken load every minute.
const DCHU_PATH = process.env.LAPSHOW_DCHU ||
  'file:///C:/Users/conta/StudioProjects/control-center-mcp/dchu.js'

let dchu
let dchuTried = false

async function loadDchu() {
  if (dchuTried) return dchu
  dchuTried = true
  try {
    dchu = await import(DCHU_PATH)
  } catch (e) {
    console.error(`[hardware] fan control unavailable: ${e.message}`)
    dchu = null
  }
  return dchu
}

/** Fan speeds, mode and CPU temperature. Null when the DLL isn't there. */
export async function fans() {
  const d = await loadDchu()
  if (!d) return null
  try {
    const s = await d.getStatus()
    return {
      mode: s.fan_mode ?? null,
      cpuRpm: s.cpu_fan_rpm ?? null,
      gpuRpm: s.gpu_fan_rpm ?? null,
      cpuDutyPct: s.cpu_fan_duty_pct ?? null,
      cpuTempC: typeof s.cpu_temp_c === 'number' ? s.cpu_temp_c : null,
      powerMode: s.power_mode ?? null,
    }
  } catch (e) {
    console.error(`[hardware] fan read failed: ${e.message}`)
    return null
  }
}

/** GPU temperature and load, straight from the NVIDIA driver. */
export async function gpu() {
  try {
    const { stdout } = await run('nvidia-smi', [
      '--query-gpu=temperature.gpu,utilization.gpu,power.draw',
      '--format=csv,noheader,nounits',
    ])
    const [t, u, w] = stdout.trim().split(',').map((x) => Number(x.trim()))
    return {
      tempC: Number.isFinite(t) ? t : null,
      utilPct: Number.isFinite(u) ? u : null,
      watts: Number.isFinite(w) ? Math.round(w * 10) / 10 : null,
    }
  } catch {
    return null // no NVIDIA GPU, or the tool isn't installed
  }
}

/**
 * Only the two modes the vendor DLL exposes safely. Custom fan curves are
 * deliberately not offered: that code path writes a raw table to firmware.
 */
export const FAN_MODES = ['auto', 'max']

export async function setFanMode(mode) {
  if (!FAN_MODES.includes(mode)) throw new Error(`Refused: unknown fan mode "${mode}"`)
  const d = await loadDchu()
  if (!d) throw new Error('Fan control is not available on this machine')
  await d.setFanMode(mode)
  return mode
}
