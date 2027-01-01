# Third-party components

Everything below is open source and is included unmodified. The license texts are in [`src/main/resources/licenses`](src/main/resources/licenses) and inside `Wavelauncher.jar`, in the `licenses` folder.

| Component | Version | License | Text |
| --- | --- | --- | --- |
| [FlatLaf, FlatLaf Extras](https://github.com/JFormDesigner/FlatLaf) | 3.8.1 | Apache-2.0 | `Apache-2.0.txt` |
| [Gson](https://github.com/google/gson) | 2.15.0 | Apache-2.0 | `Apache-2.0.txt` |
| [Error Prone annotations](https://github.com/google/error-prone) | 2.50.0 | Apache-2.0 | `Apache-2.0.txt` |
| [JSVG](https://github.com/weisJ/jsvg) | 2.2.0 | MIT | `jsvg.txt` |
| [MiG Layout](https://github.com/mikaelgrev/miglayout) | 11.4.2 | BSD-3-Clause | `miglayout.txt` |
| [TwelveMonkeys ImageIO](https://github.com/haraldk/TwelveMonkeys) | 3.15.3 | BSD-3-Clause | `twelvemonkeys.txt` |
| [Go runtime and standard library](https://go.dev) (exe only) | see release build | BSD-3-Clause | `go.txt` |
| [authlib-injector](https://github.com/yushijinhun/authlib-injector) | 1.2.8 | AGPL-3.0-or-later with the "AUTHLIB-INJECTOR" exception | inside its jar |
| [Onest](https://github.com/simpals/onest), [Tektur](https://github.com/hyvyys/Tektur), [JetBrains Mono](https://github.com/JetBrains/JetBrainsMono) fonts | | OFL-1.1 | `src/main/resources/fonts/OFL-*.txt` |

`src/main/resources/agent/authlib-injector-1.2.8.jar` is the official build. The launcher checks its checksum and passes it to the game as a Java agent. Its source code is at the link above, tag `v1.2.8`.

Icons, block pictures, skin parts and decorations were drawn for Wavelauncher.

Java, Minecraft, mod loaders and mods are not part of Wavelauncher. The launcher downloads them from their official sources when the user asks for them.
