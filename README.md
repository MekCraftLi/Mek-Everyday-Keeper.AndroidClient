# Mek Everyday Keeper · Android Client

Native Kotlin Android collector for [Mek-Everyday-Keeper](https://github.com/MekCraftLi/Mek-Everyday-Keeper.Service):
- **Phase 1**: Project skeleton, Room WAL storage, ULID identity, encrypted config & connectivity check (`/api/v1/status`)
- **Phase 2**: Foreground app timeline (`UsageStatsManager.queryEvents`), app PNG icon extraction (`entities: app_info`), privacy filter
- **Phase 3**: Battery/temp/screen/network metrics (`metric_samples`) + Outbox `WorkManager` gzip delta sync
- **Phase 4**: Wi-Fi lossless screenshot & photo CAS dedup upload (`HEAD` + streaming `PUT`)

## Build Environment (`Mek-Host`)
- `JAVA_HOME=C:\env\Java\jdk-21.0.10`
- `ANDROID_HOME=C:\env\android-sdk`
- `GRADLE_HOME=C:\env\gradle\gradle-8.11.1`
