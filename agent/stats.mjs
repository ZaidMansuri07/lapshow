// Reads this laptop's vitals. Everything here is best-effort: a machine that
// hides a sensor gets null for it rather than crashing the agent.
import si from 'systeminformation'
import os from 'node:os'
import { fans, gpu as gpuSensors } from './hardware.mjs'

const round = (n, d = 1) => (typeof n === 'number' && isFinite(n) ? Number(n.toFixed(d)) : null)
const gb = (bytes) => round(bytes / 1024 ** 3)

async function settle(label, fn) {
  try {
    return await fn()
  } catch (e) {
    console.error(`[stats] ${label} failed: ${e.message}`)
    return null
  }
}

export async function collect() {
  const [load, mem, battery, temp, disks, net, procs, graphics, fan, gpuTemp] = await Promise.all([
    settle('cpu load', () => si.currentLoad()),
    settle('memory', () => si.mem()),
    settle('battery', () => si.battery()),
    settle('temperature', () => si.cpuTemperature()),
    settle('disks', () => si.fsSize()),
    settle('wifi', () => si.networkInterfaces()),
    settle('processes', () => si.processes()),
    settle('graphics', () => si.graphics()),
    settle('fans', () => fans()),
    settle('gpu sensors', () => gpuSensors()),
  ])

  // the system drive, whichever letter it is
  const sysRoot = (process.env.SystemDrive || 'C:').toUpperCase()
  const disk =
    (disks || []).find((d) => (d.mount || '').toUpperCase().startsWith(sysRoot)) || (disks || [])[0] || null

  const online = (net || []).filter((n) => !n.internal && n.operstate === 'up' && n.ip4)
  const wifi = online.find((n) => /wi-?fi|wlan|wireless/i.test(n.iface)) || online[0] || null

  // LogonUI.exe only runs while the lock screen is up, so its presence is a
  // reliable read of whether the session is locked.
  const locked = (procs?.list || []).some((p) => /^logonui\.exe$/i.test(p.name || ''))

  const top = (procs?.list || [])
    .slice()
    .sort((a, b) => (b.memRss || 0) - (a.memRss || 0))
    .slice(0, 10)
    .map((p) => ({ name: p.name, pid: p.pid, mb: round((p.memRss || 0) / 1024, 0), cpu: round(p.cpu) }))

  return {
    v: 1,
    at: new Date().toISOString(),
    host: os.hostname(),
    platform: `${os.type()} ${os.release()}`,
    uptimeSec: Math.round(os.uptime()),
    locked,

    cpu: {
      loadPct: round(load?.currentLoad),
      cores: os.cpus()?.length ?? null,
      // systeminformation finds no sensor on this laptop; the vendor DLL does.
      tempC: round(temp?.main) ?? fan?.cpuTempC ?? null,
      tempMaxC: round(temp?.max) ?? null,
    },

    gpuSensors: gpuTemp,

    fans: fan
      ? {
          mode: fan.mode,
          cpuRpm: fan.cpuRpm,
          gpuRpm: fan.gpuRpm,
          cpuDutyPct: fan.cpuDutyPct,
          powerMode: fan.powerMode,
        }
      : null,

    memory: {
      usedGb: mem ? gb(mem.active ?? mem.used) : null,
      totalGb: mem ? gb(mem.total) : null,
      usedPct: mem ? round(((mem.active ?? mem.used) / mem.total) * 100, 0) : null,
    },

    battery: battery?.hasBattery
      ? {
          pct: battery.percent ?? null,
          charging: !!battery.isCharging,
          onAc: !!battery.acConnected,
          minutesLeft: battery.timeRemaining > 0 ? battery.timeRemaining : null,
        }
      : null,

    disk: disk
      ? {
          mount: disk.mount,
          freeGb: gb(disk.size - disk.used),
          totalGb: gb(disk.size),
          usedPct: round(disk.use, 0),
        }
      : null,

    network: wifi ? { iface: wifi.iface, ip4: wifi.ip4, type: wifi.type ?? null } : null,

    gpu: graphics?.controllers?.[0]?.model ?? null,

    topProcesses: top,
  }
}
