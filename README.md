# FlyPlugin

A small Paper plugin for **Minecraft 1.20.1** that adds a toggleable `/fly` command.

The plugin owns the flight state itself, so a player keeps flying until the command is used
again, they lose the ability through a game-mode change, or an admin takes it away.

---

## Commands

| Command | What it does | Permission |
| --- | --- | --- |
| `/fly` | Toggle your own flight on/off | `fly.command.toggle` |
| `/fly on` | Force your own flight on | `fly.command.on` |
| `/fly off` | Force your own flight off | `fly.command.off` |
| `/fly <player>` | Toggle another player's flight | `fly.command.others` |
| `/fly <player> on\|off` | Force another player's flight | `fly.command.others` + `fly.command.on`/`off` |
| `/fly reload` | Reload `config.yml` | `fly.admin` |

Alias: `/efly`.

`/fly <player>` looks up **online players only** (exact name match, case-insensitive via
Bukkit). Targeting yourself by name works and is treated as `/fly` on yourself.

Tab completion offers `on`, `off`, `reload`, and the names of online players, filtered by
what the sender is actually allowed to use.

## Permissions

| Node | Default | Meaning |
| --- | --- | --- |
| `fly.command` | op | Parent node; grants all four self-service nodes below |
| `fly.command.self` | op | Required for any `/fly` aimed at yourself |
| `fly.command.toggle` | op | Required for the bare `/fly` toggle |
| `fly.command.on` | op | Required for `/fly on` and `/fly <player> on` |
| `fly.command.off` | op | Required for `/fly off` and `/fly <player> off` |
| `fly.command.others` | op | Required to affect another player |
| `fly.admin` | op | Blanket node: bypasses every granular check and allows `/fly reload` |

`fly.admin` short-circuits all other checks, which makes it the node to hand to a staff rank
that should not be able to lock itself out.

## Configuration

`plugins/FlyPlugin/config.yml` is generated on first start:

```yaml
settings:
  persist-flight: true   # keep flight across restarts (writes data.yml)
  debug: false           # log debug lines to console

messages:
  enabled: '&aFlight &2enabled&a for &f%player%&a.'
  # ... see the generated file for the full list
  usage:
    header: '&6&lFly Command'
    line-self: '&7/fly &8- &ftoggle your own flight'
```

Every message supports `&` colour codes. `%player%` is substituted with the target's name.
The `usage.*` lines are the fallback printed for a bad argument, and lines are hidden when
the sender lacks the matching permission.

## Behaviour notes

- **Creative / spectator** already have flight from the server; the plugin never revokes it
  there, and `/fly off` in those modes only clears the plugin's grant.
- **Game-mode change**, **death/respawn** and **reconnect** all clear Bukkit's ability flags,
  so the plugin re-applies a stored grant on the next tick.
- **Fall damage** is reset whenever flight is granted, so turning flight on mid-fall is safe.
- **Persistence** uses `plugins/FlyPlugin/data.yml`, which stores the UUIDs with a grant.
  Set `settings.persist-flight: false` to make flight session-only.
- **Folia** is not supported (`folia-supported: false`).

## Building

Everything needed is on the machine. One command, from the project root:

```powershell
cd FlyPlugin
.\build.cmd
```

The finished plugin lands in `FlyPlugin\target\FlyPlugin-1.0.0.jar`.
Drop that single file into the server's `plugins/` folder and restart.

See [BUILD.md](BUILD.md) for the manual Maven command, environment quirks, and details.

## Testing locally

`test-server.cmd` in the project root spins up a throwaway Paper 1.20.1 server with the
built plugin already installed:

```powershell
cd FlyPlugin
.\test-server.cmd
```

Connect a 1.20.1 client to `127.0.0.1:25565`, run `op <YourName>` in the server console,
then try `/fly`, `/fly off`, `/fly on`.

## Installing on the server

1. Stop the server.
2. Copy `FlyPlugin-1.0.0.jar` into `<server>/plugins/`.
3. Start the server. It creates `plugins/FlyPlugin/config.yml`.
4. Give players `fly.command` (or `fly.command.self` + `fly.command.toggle`) in your
   permissions plugin, or just `/op` them for testing.
5. Test with `/fly`, then `/fly off`.

## Project layout

```
FlyPlugin/
├── pom.xml
├── BUILD.md
├── README.md
└── src/main/
    ├── java/com/example/flyplugin/
    │   ├── FlyPlugin.java     # state, config, persistence
    │   ├── FlyCommand.java    # /fly executor + tab completion
    │   └── FlyListener.java   # join/quit/respawn/gamemode sync
    └── resources/
        ├── plugin.yml
        └── config.yml
```
