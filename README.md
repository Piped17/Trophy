# Trophy

AI DISCLAIMER: This project was created via agentic development

A simple strength-training tracker.

- **Android app** (`app/`): plan workouts from a library of about 60 exercises or your own custom ones, log weight × reps,
  and see last session's numbers and your personal records next to every set. Tick a set to start a rest timer
  that buzzes when it's time for the next one. kg or lb, dark or light theme. Data lives on the phone (Room).
- **Server + web dashboard** (`server/`): the app can push its data to your own Trophy server and you can
  view your statistics in a browser.
- **Shared** (`shared/`): the sync format and personal-record math used by both.

## Requirements

- JDK 17 or newer
- Android SDK with platform 36 (Android Studio installs it). Point `local.properties` at it:
  `sdk.dir=C:/Users/<you>/AppData/Local/Android/Sdk`
- To run the server for real: Docker, or any PostgreSQL 14+

## Build and test

```sh
./gradlew :shared:test :server:test :app:testDebugUnitTest   # all tests
./gradlew :app:assembleDebug                                 # APK → app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:lintDebug
```

Install on an emulator or a phone with USB debugging: `adb install -r app/build/outputs/apk/debug/app-debug.apk`.

## Run the server

**Quick local try (no database needed):** `./gradlew :server:run -Pdev`. This uses an H2 file database in
`server/build/dev-db` and a fixed development secret. Open http://localhost:8080.

**With Postgres (Docker):**

```sh
cp .env.example .env        # then set POSTGRES_PASSWORD and a long random JWT_SECRET
./gradlew :server:buildFatJar
docker compose up -d --build
```

**Without Docker:** build the jar, then run `java -jar server/build/libs/trophy-server.jar` with these environment
variables set:

| Variable | Example |
|---|---|
| `DATABASE_URL` | `jdbc:postgresql://localhost:5432/trophy` |
| `DATABASE_USER` / `DATABASE_PASSWORD` | your Postgres credentials |
| `JWT_SECRET` | at least 32 random characters |
| `PORT` | `8080` (default) |

The schema is created and migrated automatically on start (Flyway).

## Connect the app

1. On first launch, after choosing a nickname, the app asks you to set up sync. You can also do it later in
   **Settings → Sync server**. The default `http://10.0.2.2:8080` reaches a server on your PC from the Android emulator.
2. Enter an email and a password (8+ characters) and tap **Create account**. The app pushes your history straight away,
   then syncs in the background every few hours and after each finished workout. **Sync now** in Settings forces it.
   **Skip for now** keeps the app fully offline.
3. Open the server address in a browser and sign in with the same account.

**Physical phone:** the app only allows plain HTTP to the emulator host and localhost, so a real phone needs an
`https://` address. The easiest way is Tailscale (below). Caddy or nginx with a certificate also works.

### HTTPS with Tailscale

[Tailscale](https://tailscale.com) gives the PC running the server a private HTTPS address that only your own devices
can reach. Nothing is opened to the internet, and you don't need a domain or port forwarding.

1. Install Tailscale on the PC that runs the server and on your phone, and sign in to both with the same account.
2. In the Tailscale admin console, open **DNS** and make sure **MagicDNS** and **HTTPS Certificates** are enabled.
3. Start the Trophy server as usual (it listens on port 8080), then on the same PC run:

   ```sh
   tailscale serve --bg 8080
   ```

   It prints an address like `https://my-pc.tail1234.ts.net`. The first request can take a few seconds while the
   certificate is issued.
4. In the app, go to **Settings → Sync server**, enter that address, save, and sign in. Open the same address in a
   browser on any of your Tailscale devices to see the dashboard.

`tailscale serve status` shows what is being served and `tailscale serve reset` stops it. Don't use
`tailscale funnel` for this: that publishes the server to the whole internet.

**Behind a reverse proxy:** sign-in attempts are limited to 10 per minute per client IP. Behind a proxy every
request appears to come from the proxy, so the limit applies to all users together. That's fine for one person.
For more users, forwarded-header support needs to be added for your trusted proxy.

## How it works

- The phone is the source of truth. Every row has a UUID, an `updatedAt` and a soft-delete flag.
- Database triggers give every write a number from a local counter. Sync sends the rows numbered above the
  last pushed number, so it doesn't depend on the phone's clock.
- The server upserts rows per user and ignores rows older than the copy it already has. Resending a batch
  changes nothing.
- A set with 0 reps is a placeholder. Placeholders are dropped when you finish a workout.
- Personal records per exercise: the heaviest weight, the best estimated 1RM (Epley: `weight × (1 + reps / 30)`)
  and the best single-set volume. A set that beats any of them gets a trophy badge.
- Weights are stored and synced in kg. The app and the dashboard each have their own kg/lb setting, which
  only changes what is shown and typed.
- The rest timer's end is an exact alarm (`USE_EXACT_ALARM`), so the alert is on time even when the app is in
  the background. Without notification access it still vibrates.

## Third-party code

Chart.js 4.6.3 (MIT) is vendored in `server/src/main/resources/static/vendor/` with its license.
