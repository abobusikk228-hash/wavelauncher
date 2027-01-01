# Wavelauncher

[Русская версия](README.ru.md)

A free, open source launcher for Minecraft: Java Edition on Windows, Linux and macOS. Every instance lives in its own folder with its own game version, mods, worlds and settings.

![Wavelauncher main window](docs/christmas.png)

## Download

Get the latest version from the [Releases page](https://github.com/abobusikk228-hash/wavelauncher/releases/latest).

- **Windows 10 and 11 (64-bit).** Run `Wavelauncher.exe`. On the first start it downloads Java from Mojang (about 100 MB) into its own data folder. No administrator rights are needed.
- **Linux and macOS.** Java 17 or newer is required: `java -jar Wavelauncher.jar`. The launcher downloads the right Java for the game itself.

Each release comes with `SHA256SUMS.txt`. To check a download on Windows, run `Get-FileHash Wavelauncher.exe` in PowerShell and compare the result.

## Features

- every version of the game: releases, snapshots, beta and alpha;
- Fabric, Quilt, NeoForge and Forge (Forge from Minecraft 1.6);
- mods, resource packs, shaders and modpacks from Modrinth, with dependencies and updates;
- a mod check before the game starts: if mods conflict, the launcher finds versions that work together;
- `.mrpack` modpacks: open and export;
- creating worlds in the launcher and joining them directly;
- world backups before and after playing;
- a skin editor: build a skin from parts, paint it on a 3D figure or open an image;
- winter decorations from December 1 to January 14, which can be turned off;
- five languages: English, Russian, Ukrainian, German and Spanish;
- the game log with explanations of common crashes.

![Skin editor](docs/skin-editor.png)

## Accounts

- **Microsoft**: signing in needs an application ID approved by Mojang, see [README.ru.md](README.ru.md#вход).
- **Ely.by**: the password is sent only to Ely.by and is never stored.
- **Offline**: a nickname for single player and for servers that do not check accounts.

## What changes on your computer, and how to uninstall

Wavelauncher has no installer. It does not write to the registry, does not start with the system and does not change system settings. Everything it downloads or creates is in one folder:

| System | Folder |
| --- | --- |
| Windows | `%APPDATA%\Wavelauncher` |
| macOS | `~/Library/Application Support/Wavelauncher` |
| Linux | `~/.local/share/wavelauncher` |

If there is a folder named `wavelauncher-data` next to the program, it is used instead.

To uninstall, delete the program file and this folder. **The folder also holds your worlds**, so copy the ones you want to keep from `instances` first.

## Building from source

You need JDK 21, Gradle 8, Go 1.22 or newer and `windres` from mingw-w64 (the last two only for the exe).

```
gradle test      # tests
./build.sh       # dist/Wavelauncher.jar and dist/Wavelauncher.exe
```

The launcher is in `src/main/java/wave`: `core` downloads and starts the game, `ui` draws the window. `windows` holds a small Go program that installs Java and opens the launcher. Releases are built by [GitHub Actions](.github/workflows/release.yml) from a tagged commit.

## Code signing policy

**Status: releases are not signed yet.** The project is preparing an application to SignPath Foundation. If it is accepted: free code signing provided by [SignPath.io](https://about.signpath.io), certificate by [SignPath Foundation](https://signpath.org).

- Only `Wavelauncher.exe` built by GitHub Actions from a tagged commit of this repository is submitted for signing. Files built on someone's computer and third-party programs are never signed.
- Every release is approved by hand before it is signed.
- Committers and reviewers: the owner of this repository. Changes from other people are reviewed before they are merged.
- Approvers: the owner of this repository.
- Everyone with one of these roles must use multi-factor authentication on GitHub and SignPath.
- Privacy policy: [PRIVACY.md](PRIVACY.md).

## Privacy

There is no telemetry, no advertising and no analytics. Which services the launcher contacts and why is described in [PRIVACY.md](PRIVACY.md).

## License

Wavelauncher is free software under the [GNU General Public License, version 3](LICENSE). Bundled components keep their own licenses, see [THIRD-PARTY.md](THIRD-PARTY.md).

Wavelauncher is not affiliated with Mojang, Microsoft, Modrinth or Ely.by. Minecraft is a trademark of Mojang Synergies AB.
