# lapshow

See your laptop from your phone — battery, CPU, memory, disk, uptime — from anywhere,
with no port forwarding, no tunnel and no server to pay for.

<p align="center">
  <em>laptop → gist → phone</em>
</p>

## How it works

Your phone can't dial your laptop: it sits behind your router and probably behind your
ISP's CGNAT too, so there's no address to call. lapshow turns that around. **The laptop
pushes**, the phone reads.

```
┌──────────────┐   PATCH every 60s   ┌─────────────┐   GET    ┌───────────┐
│ laptop agent │ ──────────────────► │ GitHub gist │ ───────► │ phone app │
│   (Node)     │                     │ status.json │          │  + widget │
└──────────────┘                     └─────────────┘          └───────────┘
```

The gist is the whole database. It's free, it's already tied to a GitHub account you
have, and nothing on your laptop listens on a port — so there is nothing to expose.

When the laptop sleeps the pushes stop, the reading goes stale, and the app says
*asleep · last seen 18:42* instead of pretending.

## Laptop agent

Needs Node 18+ and the [GitHub CLI](https://cli.github.com) already logged in
(`gh auth status`). The agent borrows that token rather than storing a new one.

```bash
cd agent
npm install
npm run setup     # creates the secret gist, prints its id
npm start         # pushes every 60 seconds
```

`npm run setup` prints a gist id. Type it into the phone app once.

Collected via [systeminformation](https://systeminformation.io): CPU load and cores,
memory, battery (level, charging, AC, time left), system disk, uptime, network
interface, GPU, and the five heaviest processes. CPU temperature is included *when the
machine exposes a sensor* — many laptops, including the one this was written on, don't.

Settings worth knowing:

| | |
|---|---|
| `LAPSHOW_INTERVAL_MS` | push interval, default `60000` |
| `agent/config.json` | the gist id; delete it to start over |
| `npm run once` | one push, then exit — handy for testing |

### Keeping it running

The agent only reports while it is running, so install the scheduled task:

```powershell
powershell -ExecutionPolicy Bypass -File agent\install-task.ps1
```

That registers **lapshow-agent** with two triggers: at logon, and every ten minutes
as a self-heal. The repeat matters — the agent once stopped without a reboot, and a
logon trigger alone would not have noticed. `run-agent.cmd` refuses to start a second
agent, so the repeat costs nothing, and `start-agent.vbs` keeps the console window off
your screen. It is set to run on battery and never time out.

Remove it with `Unregister-ScheduledTask -TaskName lapshow-agent -Confirm:$false`.

## Phone app

Android 8.0+. Install the APK from
[Releases](https://github.com/ZaidMansuri07/lapshow/releases), open it, paste the gist
id, done.

- **App** — battery as the headline, then CPU, memory and disk as meters that turn amber
  past 75% and red past 90%, then uptime, network, GPU and the heaviest processes.
  Refreshes every ten seconds while open.
- **Widgets** — four sizes in the picker: **4×2** (everything, plus free disk and uptime),
  **4×1** (one line), **2×2** (battery large), **2×1** (battery at a glance). All four
  render the same widget; the layout follows the box it's given, so resizing re-flows it
  rather than squashing it. Android won't refresh widgets faster than every 15 minutes,
  so that's the cadence; tap one to open the app for a live view.

The first read goes through the GitHub API to learn the gist owner, then every read after
that uses the raw URL, which has no rate limit.

## Locking the laptop

The padlock in the header locks the session — one tap, no dialog. It turns green and
goes inert once the laptop is locked.

**There is no unlock, and there cannot be.** Windows will not release a locked session
without the password; no API exposes it. The lock state is read from whether
`LogonUI.exe` is running, and it is shown next to the hostname so you can tell at a
glance. It also explains a black screen if the screen viewer ever lands: Windows
refuses to capture a locked session.

## Ending a process from the phone

Commands travel the other way through the same gist: the phone writes `command.json`,
the agent picks it up within ten seconds, acts, and reports the outcome in the next
reading.

Reading needs no credentials. **Writing does** — a GitHub token with only the `gist`
scope, entered once in the app under *Change*. Without it lapshow is read-only and the
End buttons don't appear. The token lives in the app's private storage and is never
committed or baked into a build.

Two fences on the agent side, because a remote kill switch deserves them:

- A list of processes it will never end — `csrss`, `lsass`, `winlogon`, `services`,
  `explorer`, `dwm`, the agent itself and friends. Ending one of those bluescreens
  Windows or throws you out of your session.
- Before killing, it re-checks that the pid still belongs to the process the phone
  named. Pids get recycled; without this, a stale tap could hit something else.

Both paths are tested: a `notepad.exe` sent from outside was ended in under a second,
and an `explorer.exe` request came back *"Refused: explorer.exe keeps Windows running"*.

## Privacy

The gist is **secret** — unlisted, absent from your profile, not indexed, and not
returned by the API that lists a user's gists. Guessing the id is not a realistic
attack: it's 32 hex characters, and GitHub allows 60 unauthenticated requests an hour.

What actually puts it at risk is the id *leaking* — a screenshot, a commit, an APK built
with it inside. That's why nothing here bakes it in. The token matters far more than the
id: it can write to all your gists, so treat it like a password and revoke it at
[github.com/settings/tokens](https://github.com/settings/tokens) if it ever gets out.

What the gist holds: battery level, load figures, hostname, LAN IP and the names of your
five heaviest processes.

The app asks for `INTERNET` and nothing else.

## Not here yet

Live screen viewing. It needs a direct connection — Tailscale is the sane way — and
Windows refuses to capture a locked session anyway, so it's a separate piece of work.

## Build

```bash
cd android
./gradlew assembleDebug
```
