## Summary
Brief overview of the changes in this pull request.

## Affected Components
- [ ] Windows Receiver (`windows/`)
- [ ] Android Companion (`android/`)
- [ ] Wire Protocol (`docs/PROTOCOL.md`)
- [ ] Documentation / CI

## Verification Checklist
- [ ] `dotnet build windows/AudioHub.csproj` succeeds cleanly
- [ ] `./gradlew assembleDebug` in `android/` succeeds cleanly
- [ ] Protocol changes (if any) are synced across Windows, Android, and `docs/PROTOCOL.md`
- [ ] No local paths, build artifacts, or credentials committed
