# Wavelauncher

[Русская версия](README.ru.md)

A free, open source launcher for Minecraft: Java Edition on Windows, Linux and macOS. Every instance lives in its own folder with its own game version, mods, worlds and settings.

![Wavelauncher main window](docs/main.jpg)

<details><summary>Light theme</summary>

![Light theme](docs/light.jpg)

</details>

## Download

Get the latest version from the [Releases page](https://github.com/abobusikk228-hash/wavelauncher/releases/latest).

- **Windows 10 and 11 (64-bit).** Run `Wavelauncher.exe`. On the first start it downloads Java from Mojang (about 100 MB) into its own data folder. No administrator rights are needed.
- **Linux and macOS.** Java 17 or newer is required: `java -jar Wavelauncher.jar`. The launcher downloads the right Java for the game itself.

When a new version comes out, the launcher offers to update itself, see [Updates](#updates).

Each release comes with `SHA256SUMS.txt`. To check a download on Windows, run `Get-FileHash Wavelauncher.exe` in PowerShell and compare the result. `gh attestation verify Wavelauncher.exe --repo abobusikk228-hash/wavelauncher` shows that the file was built on GitHub from this code.

## Features

- every version of the game: releases, snapshots, beta and alpha;
- Fabric, Quilt, NeoForge and Forge (Forge from Minecraft 1.6);
- mods, resource packs, shaders and modpacks from Modrinth, with dependencies and updates;
- speeding up the game with one button: mods that draw the same world faster and lighter settings, all of it can be undone;
- a virus check: mods, resource packs and shaders are looked through before they are installed and before the game starts;
- a mod check before the game starts: if mods conflict, the launcher finds versions that work together;
- `.mrpack` modpacks: open and export;
- a list of servers from all your instances: who is playing now, one button to join, and a catalog to find new ones;
- playing with a friend in your own world, without a server, hosting or Radmin VPN;
- inviting a friend: a code gives them the same instance and takes them to your world or server;
- creating worlds in the launcher and joining them directly;
- world backups before and after playing;
- a skin editor: build a skin from parts, paint it on a 3D figure or open an image;
- the Ely.by and LittleSkin catalogs of ready skins: search, topics and the skin of any player by nickname;
- skins of other players on servers that do not check the license, including players on other launchers;
- a winter forest from Minecraft with falling snow in the background, and Christmas decorations from December 1 to January 14; both can be turned off;
- five languages: English, Russian, Ukrainian, German and Spanish;
- the game log with explanations of common crashes.

![Skin editor](docs/skin-editor.jpg)

## Speeding up the game

The **Speed up** button on the page of an instance shows what takes frames away from the game. You switch on what you agree to, and the launcher does it:

![Speed up the game](docs/boost.jpg)

- **Speed mods** from Modrinth: Sodium or Embeddium, Lithium, FerriteCore, EntityCulling and others, whatever exists for your version. The world looks the same. They get on with your own mods: if one does not, the launcher takes another version of it or leaves it out. A game without mods gets Fabric, or Forge for old versions.
- **Shaders off**, if they are on: they take more frames than everything else.
- **A simpler picture**: render distance, clouds, particles and shadows. Two levels, and the window says what exactly will change.
- **No frame limit**: the game stops holding itself at 60 or 120 frames.
- **Memory**, if the game has too little or took almost all of it.
- **The strong graphics card**, on Windows computers with two of them: Windows often runs Minecraft on the weak one.

**Put it back** returns everything as it was: mods, settings, shaders, memory. What you changed yourself after that stays.

To see the frames per second, press **F3** in the game. How many you gain depends on the computer. If it has an old built-in graphics card, the picture settings help the most.

While the game runs, the launcher itself stops its snow and other animations and hardly uses the processor.

## Virus check

Viruses for Minecraft usually pretend to be mods and cheats. So everything that comes into an instance from Modrinth, from a file, by a friend's code or with an `.mrpack` is first put aside and checked. The files get into their places only if nothing is wrong.

![The launcher found a virus in a mod](docs/virus.jpg)

The check runs nothing. It reads the file and looks for what a mod should not have:

- reading browser passwords, Discord, Telegram and launcher logins, crypto wallets;
- sending away the Minecraft login key;
- turning off Windows protection, adding itself to startup, downloading programs;
- hidden code, and programs inside a mod, resource pack or shader;
- signs of known viruses such as fractureiser.

On Windows new files are also scanned by the built-in antivirus if it is on.

- **Looks like a virus.** The launcher does not install such a file and does not start the game with it.
- **A suspicious file.** Honest mods can look like this too, so you decide. If you keep the file, the launcher does not ask about it again.
- **Files you put into the folder yourself** are checked when the game starts. To check the whole instance, open **… → Check for viruses**.
- **What other antiviruses say** opens the page of the file on [VirusTotal](https://www.virustotal.com) in the browser. The file itself is not sent there. If they do not know it yet, the page is empty.

![A suspicious file: you decide](docs/virus-suspect.jpg)

**The check is not a full guarantee.** A well hidden virus can get past it and past the antivirus, so take mods only from places you trust. The check can be turned off in **Settings → Safety**.

## Servers

The **Servers** page shows the servers from the lists of all your instances: how many people are playing, the response time and the **Play** button, which starts the right instance and joins at once.

![Server list](docs/servers.jpg)

**Find a new one** opens the server catalog of [Modrinth](https://modrinth.com/discover/servers). You can keep only servers that need no license, servers in your language, and servers with or without mods. If a server has its own modpack, the launcher installs it and checks it for viruses.

The servers are added to the catalog by their owners. The launcher does not check who runs them, so do not use a password there that you use anywhere else.

## Playing with a friend without a server

Your friend can join your ordinary single-player world:

1. Press **Invite a friend** on the page of the instance and choose **To my world**. Send the invitation in any messenger.
2. Press **Play**, enter the world and open it to LAN. The launcher shows which buttons to press, they differ between versions.
3. Your friend opens Wavelauncher, presses **Join a friend by code** and pastes the whole message. They get the same instance, and the game joins you.

![Invite a friend to your world](docs/invite.jpg)

You need no server, no hosting, no Radmin VPN and no router settings: the connection goes through the free [e4mc](https://e4mc.link) service. It works from Minecraft 1.7.6, with a license and without one, also when only one of you has it.

- **Keep the launcher and the world open while you play.** If the launcher is closed, the address disappears, and next time your friend needs a new invitation.
- **Anyone who has the code can join,** so send it only to friends. The **Stop letting friends in** button closes the world to them.
- e4mc is run by other people. If it does not work, the launcher says so and keeps trying.
- What the service sees is described in [PRIVACY.md](PRIVACY.md).

## Inviting a friend to a server

**Invite a friend** on the page of an instance makes a code. It holds the game version, the loader, the enabled mods, resource packs and shaders in the same versions and the address. To play on a server instead of your world, choose **To a server** and enter its address.

![Your friend pasted the invitation](docs/join.jpg)

- **The server has to be reachable for your friend.** Addresses like `192.168.0.5` work only inside one network, for example over Radmin VPN.
- **Mods come from Modrinth.** Files that are not there do not fit into the code. The launcher names them to both of you, and you have to pass them on separately.
- **When your mods change,** send a new code: your friend's instance is updated, and their worlds, settings and own mods stay.
- Mod settings and worlds are not in the code.

The code is not uploaded anywhere, everything is inside it. Anyone who has it can read the server address and the mod list, so do not publish it if the server is private.

## Ready skins

**Find a ready one** on the skins page opens the skin catalogs. A skin from there can be put on, saved or changed in the editor.

![Catalog of ready skins](docs/skin-catalog.jpg)

- **[Ely.by](https://ely.by/skins)**: search by tags in English and Russian.
- **[LittleSkin](https://littleskin.cn/skinlib)**: a large Chinese catalog with a lot of anime. Names are in Chinese and English, so search with an English word or pick a topic.
- **By nickname**: the skin of any player from Ely.by, TLauncher or a licensed account.

The skins are uploaded by players and moderated by these sites. The launcher hides skins whose tags or names are for adults or refer to Nazis, but they are written by the authors, so something may slip through.

**Other sites** opens NameMC, LABY, The Skindex and Planet Minecraft in the browser. An image downloaded there can be dragged into the launcher window.

## Skins of other players

Minecraft takes skins from the server, and a server that does not check the license has none to give. So everyone there looks like the default character, and since 1.20.2 you do not even see your own skin. Other launchers work around this by looking skins up by nickname, each in its own place.

Wavelauncher looks in three places: Ely.by, TLauncher and the licensed accounts of Mojang. Which one comes first is set in **Settings → Player skins**, where the search can also be turned off. A skin sent by the server always wins. No mods are needed, and it works on the versions and loaders the launcher can start.

For others to see **your** skin it has to lie where their launcher looks: on Ely.by or in TLauncher under the same nickname. If the server owner installs [SkinsRestorer](https://modrinth.com/plugin/skinsrestorer), everyone sees all skins whatever launcher they use. The **Who sees my skin** button on the skins page shows what is stored under a nickname in each place.

The launcher has to stay open while you play, otherwise skins stop loading.

## Updates

On start the launcher asks GitHub whether there is a newer release. If there is, it shows a bar with an **Update** button. Nothing is downloaded until you press it. The launcher then downloads `Wavelauncher.jar` of the new release, compares its SHA-256 with the one GitHub reports, tries to start it and restarts.

- `Wavelauncher.exe` itself is not changed: the new version is stored in the data folder, and the program opens it instead of the built-in one. If the new version does not open, the built-in one is used again.
- On Linux and macOS `Wavelauncher.jar` is replaced. On Windows a separately started `Wavelauncher.jar` only shows a link to the new version.
- The check on start can be turned off in the settings.

Versions before 1.6.0 cannot update themselves and have to be downloaded once by hand.

## Accounts

- **Microsoft**: signing in needs an application ID approved by Mojang, see [README.ru.md](README.ru.md#вход).
- **TLauncher**: type your nickname, and the launcher finds your skin there. The password is not needed: in the game such an account only gives you the nickname and the skin.
- **Legacy Launcher**: pick the way you log in there, which is Ely.by, Microsoft or just a nickname.
- **Ely.by**: the password is sent only to Ely.by and is never stored.
- **LittleSkin**: for accounts from HMCL, PCL and similar launchers.
- **Another login server**: any server that works with [authlib-injector](https://github.com/yushijinhun/authlib-injector). Type its address or just the address of the website.
- **Offline**: a nickname for single player and for servers that do not check accounts.

![Where is your account from?](docs/accounts.jpg)

On Windows the login keys are encrypted by Windows itself, so a stolen file is useless on another computer. How the launcher is protected and where to report a hole: [SECURITY.md](SECURITY.md).

## What changes on your computer, and how to uninstall

Wavelauncher has no installer. It does not start with the system. Everything it downloads or creates is in one folder:

| System | Folder |
| --- | --- |
| Windows | `%APPDATA%\Wavelauncher` |
| macOS | `~/Library/Application Support/Wavelauncher` |
| Linux | `~/.local/share/wavelauncher` |

On Windows the folder is `C:\ProgramData\Wavelauncher-…` if the user name has letters that are not in the system encoding (for example a Russian name on English Windows): Java cannot open files from such a folder. Other users of the computer have no access to it.

If there is a folder named `wavelauncher-data` next to the program, it is used instead.

One thing is kept outside this folder, and only if you turn it on: the request to run the game on the strong graphics card. Windows keeps such requests in the registry, in `HKEY_CURRENT_USER\Software\Microsoft\DirectX\UserGpuPreferences`, and shows them in **Settings → System → Display → Graphics**. The **Graphics card** switch in the launcher settings removes it.

To uninstall, turn that switch off if you used it, then delete the program file and this folder. **The folder also holds your worlds**, so copy the ones you want to keep from `instances` first.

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

Wavelauncher is not affiliated with Mojang, Microsoft, Modrinth, e4mc, Ely.by, LittleSkin or TLauncher. Minecraft is a trademark of Mojang Synergies AB.
