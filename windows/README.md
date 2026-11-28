# Audio Hub — Windows Receiver

The Windows `.NET 8` WPF receiver and control server for **Audio Hub**. See the [root README](../README.md) for full documentation and [docs/PROTOCOL.md](../docs/PROTOCOL.md) for the wire protocol.

## Requirements
- Windows 10 (version 2004+) or Windows 11 (x64)
- [.NET 8 Desktop Runtime](https://dotnet.microsoft.com/download/dotnet/8.0) (to run) or **.NET 8 SDK** (to build)

## Build & Publish
```powershell
# Run in development
dotnet run

# Publish single-file AudioHub.exe (requires .NET 8 Desktop Runtime)
dotnet publish -c Release

# Publish fully self-contained single-file AudioHub.exe (no .NET install required)
dotnet publish -c Release --self-contained true -p:IncludeNativeLibrariesForSelfExtract=true -p:EnableCompressionInSingleFile=true
```
Output binary: `bin/Release/net8.0-windows10.0.19041.0/win-x64/publish/AudioHub.exe`

## Python Test Utilities (`tools/`)
```bash
python tools/find_pc.py
python tools/send_test_tone.py <pc-ip> 5 --code <6-digit-code>
python tools/mixer_client.py <pc-ip> --code <6-digit-code>
```
