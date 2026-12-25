# PF Labs for Windows

A WinUI 3 app that runs PF Bench on a PC, with the same tests and the same scale as the phone app.

| Folder | What it is |
| --- | --- |
| `Engine/` | `pfbench.dll`: the phone app's C++ engine (`android/engine`) plus Direct3D graphics, storage and live readings for Windows |
| `Core/` | Scoring, the steps of a run, history and wording. No Windows APIs, so it's easy to test |
| `Core.Tests/` | Tests, including one that reads the phone app's scoring file and fails if the two differ |
| `App/` | The app itself |
| `tools/` | Icons, screenshots and sample data for CI |

## Building

You need Visual Studio 2022 or newer with the C++ Clang tools, and the .NET 10 SDK.

```powershell
cmake -S windows/Engine -B windows/Engine/build/x64 -A x64 -T ClangCL
cmake --build windows/Engine/build/x64 --config Release
dotnet run --project windows/App -p:Platform=x64
dotnet test windows/Core.Tests
```

For the Store package, add `-p:Store=true` to `dotnet build`. CI builds it for x64 and Arm on every pull request that touches this folder. It's unsigned on purpose: Microsoft signs it after certification.

## Rules worth knowing

- **One PF Bench.** The quick tests come first, then the real-world work (physics, text, search, navigation) that used to be PF Bench Full on phones. The phone also tests documents and photos, which use Android's own code, so those two stay there.
- **Clang only.** The phone app is built with Clang, and a different compiler would move the scores.
- **Plugged in counts.** Phones are the opposite. A laptop on battery slows itself down, so battery runs are saved but marked.
- **Change scoring in both places.** `Core/BenchScoring.cs` and the phone's `BenchScoring.kt` have to match.
- **Nothing leaves the PC.** Results are saved in one file and can be exported. Posting to a PC leaderboard isn't built yet, because Windows has no Play Integrity to prove a score is real.
- **No temperature or power draw.** Windows doesn't give normal apps those readings.
