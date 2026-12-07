# SMS Forwarder

A small Android app that forwards SMS and incoming-call alerts from a spare phone to a Discord
channel, with on-device caller ID.

- **SMS from both SIMs** → Discord, through a webhook (paste the URL, press *Save & test*).
- **Caller ID without a cloud service:** the phone's contacts, offline number data
  ([libphonenumber](https://github.com/google/libphonenumber): mobile / landline / VoIP / toll-free,
  location, original carrier), and your own labels.
- **Calls:** holds Android's *Caller ID & spam* role to report incoming calls, show the network's
  caller verification where the carrier provides it, and optionally block numbers on your spam list.
- **Plain-language warnings:** a code from a personal number, a link from an unknown sender, a
  foreign or VoIP number, or a sender name that could be faked.
- **MFA codes:** hidden behind a Discord spoiler and deleted from the channel after a few minutes.

## Security model

- Messages are stored in Discord as readable text. Protect the Discord account with 2FA and keep the
  channel private (only you, no bots).
- The webhook URL can **post** to the channel but can't read it. It lives only in app-private
  storage, is excluded from backups, and release builds aren't debuggable.
- SMS text is treated as untrusted: no pings (`allowed_mentions` is empty), markdown is escaped so
  disguised links don't render, and URLs are wrapped so Discord doesn't fetch or preview them.
- Only the system can deliver SMS to the app (`BROADCAST_SMS`) or bind the call screener
  (`BIND_SCREENING_SERVICE`).
- Caller ID runs on the phone. Nothing is looked up online. A remote provider can be plugged in
  through `CallerIdProvider`, but it would learn every number that contacts the phone.
- SMS is weak as an MFA channel to begin with (SIM swap, interception). Prefer passkeys or an
  authenticator app wherever a service offers them.

## Build

JDK 21 and the Android SDK (platform 36).

```bash
./gradlew :app:testDebugUnitTest   # unit tests
./gradlew :app:assembleDebug       # debug build (dev.anndev.smsforwarder.debug)
./gradlew :app:assembleRelease     # release build, signed if SMSFWD_* signing props are set
```

Release signing reads `SMSFWD_STORE_FILE`, `SMSFWD_STORE_PASSWORD`, `SMSFWD_KEY_ALIAS` and
`SMSFWD_KEY_PASSWORD` from `~/.gradle/gradle.properties`. Keystores never go in the repo.
