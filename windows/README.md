# PF Labs for Windows

A WinUI 3 app for testing a PC: PF Bench (same tests and scale as the phone app), PF Volume, a throttle test, screen, keyboard and speaker checks, a live inspector and a Device Passport.

| Folder | What it is |
| --- | --- |
| `Engine/` | `pfbench.dll`: the phone app's C++ engine (`android/engine`) plus PF Volume's Direct3D shader, storage, live readings and parts info for Windows |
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
- **Nothing leaves the PC.** Results are saved in one file and can be exported. The app only goes online to fetch the phone leaderboard. Posting to a PC leaderboard isn't built, because Windows has no Play Integrity to prove a score is real.
- **PF Volume isn't on the phone's scale.** Same scene, bigger picture. Only PF Bench compares across phones and PCs.
- **Temperature is only shown when the PC maker provides a sensor.** Windows doesn't give normal apps the processor's own reading. Power draw comes from the battery, so it's only known on a laptop.
- **Don't name a bound property `Single`.** The markup compiler reads it as a number type and stops with an empty WMC9999 error.
