# AGENTS.md

Guidance for AI coding agents working in this repo. Keep it tool-neutral.

## What this is

Single-module Android app (`:app`, Kotlin, Jetpack Compose, minSdk 31, compile/target 36) that
forwards SMS and incoming-call alerts to a Discord webhook, with on-device caller ID. See
README.md for the feature list and security model.

## Layout (`app/src/main/java/dev/anndev/smsforwarder/`)

- `sms/SmsReceiver` and `calls/ScreeningService`: entry points. They must stay fast: they only
  write a log entry and enqueue work (`work/Forwarding`). The call screener has a few seconds to
  answer and decides blocking from local data only.
- `work/ForwardWorker`: caller lookup, risk warnings, Discord post, retries. `DeleteWorker` removes
  code messages after `Settings.codeDeleteMinutes`.
- `callerid/`: `PhoneNumbers` (libphonenumber classification, pure), `CallerInfo` +
  `RiskAssessment` (pure), `CallerIdentifier` (contacts + labels + `CallerIdProvider`s).
  New lookup sources implement `CallerIdProvider` and are registered in `Graph.init`.
- `discord/`: `MessageFormatter` (pure; all SMS text is untrusted, see its KDoc) and
  `DiscordWebhook` (OkHttp; `Ok` / `Retry` / `Fail`).
- `otp/OtpDetector`: pure heuristic for verification codes (EN/HE/RU keywords).
- `data/`: `Settings` (SharedPreferences), `LabelStore` + `ActivityLog` (JSON via AtomicFile,
  exposed as `StateFlow`). No database on purpose.
- `ui/`: Compose screens (Setup, Activity, Labels). No navigation library: tabs in `MainActivity`.

## Rules

- Keep pure logic (formatting, detection, classification, risk) free of Android types, and cover it
  with JVM unit tests in `app/src/test`. Tests use real `org.json` and libphonenumber.
- Use libphonenumber's example numbers in tests (`getExampleNumberForType`); made-up numbers are
  often unallocated and parse as invalid.
- Never log or store the webhook URL anywhere except `Settings`. Never commit keystores, webhook
  URLs, phone numbers or other personal data (this repo is public).
- Commits: English, authored as `anndev-org` with the GitHub noreply address (set in repo config).

## Commands

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
./gradlew :app:assembleRelease   # signed when SMSFWD_* props exist in ~/.gradle/gradle.properties
```

Toolchain is pinned to what builds offline here: AGP 9.0.0 (built-in Kotlin), Kotlin compiler
2.4.21 via the classpath, Compose BOM 2026.06.00. Newer androidx releases (core 1.19+) need
compileSdk 37 and AGP 9.1+, so bump them together.
