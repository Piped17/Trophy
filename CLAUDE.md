# Trophy

Android workout tracker (`app/`), Ktor sync server + web dashboard (`server/`), and shared
Kotlin models/PR math (`shared/`). One Gradle build; JDK 17+ toolchain.

## Commands (run from this folder; on Windows use `gradlew.bat`, or `./gradlew` in Git Bash)
- Shared tests: `./gradlew :shared:test`
- Server tests: `./gradlew :server:test` (H2 in Postgres mode, no Docker needed)
- App unit tests (Robolectric): `./gradlew :app:testDebugUnitTest`
- App build: `./gradlew :app:assembleDebug` → `app/build/outputs/apk/debug/app-debug.apk`
- App lint: `./gradlew :app:lintDebug`
- Run server locally on H2: `./gradlew :server:run -Pdev` → http://localhost:8080
- Everything: `./gradlew :shared:test :server:test :app:testDebugUnitTest :app:assembleDebug :app:lintDebug`

## Conventions
- Weights are stored in kg; timestamps are epoch millis.
- Every synced row has a UUID `id`, `updatedAt` and a soft-delete `deleted` flag. Never hard-delete synced rows.
- Sync is push-only: the phone is the source of truth; the server upserts by id per user and ignores older rows.
- Pending changes are found by `changeSeq`, which SQLite triggers set (`app/.../data/db/SyncTracking.kt`).
  Never set it in code. A new synced table needs its triggers listed there. Every Room builder must call `withSyncTracking()`.
- All sync, sign-in and server-change operations go through `SyncRepository`, which holds one lock.
- Wire DTOs and record (PR/e1RM) math live in `shared/` only. Don't duplicate them.
- Server schema changes go in a new Flyway migration in `server/src/main/resources/db/migration`.
- Room schema changes bump the DB version and add a migration; schemas are exported to `app/schemas`.

## Branches
- `main` is production: only release merges from `dev` land there, done by a human. Never push or commit to it.
- `dev` is the integration branch. Branch every change off an up-to-date `dev` (`feat/…`, `fix/…`, `docs/…`, …)
  and open the PR against `dev` (`gh pr create --base dev`).
- A release is a PR from `dev` into `main`, merged by a human.
