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

The agent only reports while it's running. To start it at logon:

```powershell
schtasks /create /tn lapshow-agent /sc onlogon /rl limited ^
  /tr "cmd /c cd /d C:\path\to\lapshow\agent && node agent.mjs" /f
```

Remove it with `schtasks /delete /tn lapshow-agent /f`.

## Phone app

Android 8.0+. Install the APK from
[Releases](https://github.com/ZaidMansuri07/lapshow/releases), open it, paste the gist
id, done.

- **App** — battery as the headline, then CPU, memory and disk as meters that turn amber
  past 75% and red past 90%, then uptime, network, GPU and the heaviest processes.
  Refreshes every ten seconds while open.
- **Widget** — host, awake dot, battery, CPU, memory, and last-seen. Resizable; the taller
  sizes add a line with free disk and uptime. Android won't refresh widgets faster than
  every 15 minutes, so that's the cadence; tap it to open the app for a live view.

The first read goes through the GitHub API to learn the gist owner, then every read after
that uses the raw URL, which has no rate limit.

## Privacy

The gist is **secret** — unlisted, not on your profile, not indexed — but secret is not
private: anyone who gets the id can read it. What's in there is battery level, load
figures, your machine's hostname, its LAN IP and process names. Decide for yourself
whether that matters; if it does, delete the gist and the agent will need a new one.

The app asks for `INTERNET` and nothing else.

## Not here yet

Live screen viewing. It needs a direct connection — Tailscale is the sane way — and
Windows refuses to capture a locked session anyway, so it's a separate piece of work.

## Build

```bash
cd android
./gradlew assembleDebug
```
