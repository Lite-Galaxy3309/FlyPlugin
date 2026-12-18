# Build & test

Everything needed to build is now on the machine. Two helper scripts at the project root do
the work.

## Build

```powershell
cd C:\Users\minec\Documents\Minecraft-Work
.\build.cmd
```

Output: `FlyPlugin\target\FlyPlugin-1.0.0.jar` (~14 KB).

`build.cmd` is a thin wrapper around Maven that also works around two environment quirks:

- **`JAVA_HOME` is pinned to JDK 17** (`C:\Program Files\Java\jdk-17`). The Java first on
  `PATH` is 25, which is not what Paper 1.20.1 runs on.
- **The local repository lives in the workspace** (`-Dmaven.repo.local=.m2repo`). Maven's
  default `%USERPROFILE%\.m2\repository` is outside the writable area the agent runs in.
  The cache is ~56 MB; delete `.m2repo` to force a clean re-download.

Equivalent manual command:

```powershell
cd C:\Users\minec\Documents\Minecraft-Work\FlyPlugin
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-17'
& ..\apache-maven-3.10.0\bin\mvn.cmd -B clean package `
    "-Dmaven.repo.local=C:\Users\minec\Documents\Minecraft-Work\.m2repo"
```

> In PowerShell, always quote `-D...` arguments. Unquoted, PowerShell eats the leading `-D`
> and Java reports `ClassNotFoundException: /mojang/eula/agree=true`.

## Test server

```powershell
cd C:\Users\minec\Documents\Minecraft-Work
.\test-server.cmd
```

This creates a throwaway `testserver\` folder, copies in `paper-1.20.1-196.jar` and the
freshly built plugin, accepts the EULA, sets `online-mode=false` and a flat world, then
starts Paper with the console attached so you can type commands.

Then:

1. Connect a 1.20.1 client to `127.0.0.1:25565`.
2. In the server console type `op <YourName>`.
3. In game run `/fly` — you should start hovering.
4. Run `/fly off` to drop, `/fly on` to fly again.

`testserver\` is disposable; delete it any time. Re-running `test-server.cmd` re-copies the
current jar, so rebuild with `build.cmd` first after any source change.

## Optional: drive the console over RCON

`_tools\Rcon.java` is a small standalone RCON client, useful for scripting commands without
typing into the server console. It needs `rcon.password` set in `server.properties` (the
throwaway server does not enable RCON by default; add `enable-rcon=true`,
`rcon.port=25575`, `rcon.password=testpass` and restart).

```powershell
# compile once
& "C:\Program Files\Java\jdk-17\bin\javac.exe" -d _tools\out _tools\Rcon.java

# run one or more commands
& "C:\Program Files\Java\jdk-17\bin\java.exe" -cp _tools\out Rcon testpass "plugins" "list"
```

Note: RCON against a real Paper server may close the connection where a spec-compliant mock
server accepts it. That is a server-side RCON quirk, not a plugin issue — the in-game test
above is the reliable path.

## Environment

| Requirement | Status |
| --- | --- |
| JDK 17 | `C:\Program Files\Java\jdk-17` (17.0.12) |
| Maven 3.10.0 | `apache-maven-3.10.0\` in the project root |
| Paper 1.20.1 build 196 | `paper-1.20.1-196.jar` in the project root |
| `paper-api` 1.20.1 | cached in `.m2repo\` |
| Network to repo.papermc.io / Maven Central | working (via VPN) |

## Verified

- `mvn clean package` → **BUILD SUCCESS**, no warnings, no deprecation notes.
- Jar contents: `plugin.yml`, `config.yml` (with `${project.*}` filtered), and the three
  compiled classes.
- Real Paper 1.20.1 server: `[FlyPlugin] Loading server plugin FlyPlugin v1.0.0` followed by
  `[FlyPlugin] Enabling FlyPlugin v1.0.0` — no errors, `config.yml` generated on disk.
