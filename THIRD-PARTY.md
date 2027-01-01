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
| [Kwik](https://github.com/ptrd/kwik) | 0.13.1 | LGPL-3.0-or-later | `LGPL-3.0.txt`, `Wavelauncher.txt` |
| [Agent15](https://github.com/ptrd/agent15) | 4.0 | LGPL-3.0-or-later | `LGPL-3.0.txt`, `Wavelauncher.txt` |
| [HKDF](https://github.com/patrickfav/hkdf) | 2.0.0 | Apache-2.0 | `Apache-2.0.txt` |
| [SipHash](https://github.com/whitfin/siphash-java), repackaged by [io7m](https://github.com/io7m-com/siphash-java) | 2.0.1 | MIT | `siphash.txt` |
| [Go runtime and standard library](https://go.dev) (exe only) | see release build | BSD-3-Clause | `go.txt` |
| [authlib-injector](https://github.com/yushijinhun/authlib-injector) | 1.2.8 | AGPL-3.0-or-later with the "AUTHLIB-INJECTOR" exception | inside its jar |
| [Onest](https://github.com/simpals/onest), [Tektur](https://github.com/hyvyys/Tektur), [JetBrains Mono](https://github.com/JetBrains/JetBrainsMono) fonts | | OFL-1.1 | `src/main/resources/fonts/OFL-*.txt` |

`src/main/resources/agent/authlib-injector-1.2.8.jar` is the official build. The launcher checks its checksum and passes it to the game as a Java agent. Its source code is at the link above, tag `v1.2.8`.

Icons, block pictures, skin parts and decorations were drawn for Wavelauncher. The winter forest in the background, `src/main/resources/scenes`, is a pair of screenshots taken for it in Minecraft with the [Complementary](https://www.complementary.dev) shaders; the game and its textures belong to Mojang.

To let a friend into your world, the launcher talks to the relay of [e4mc](https://e4mc.link). This code was written for Wavelauncher after the [public source code of the relay](https://github.com/vgskye/e4mc-quiclime) and contains no parts of it or of the e4mc mod. Wavelauncher is not affiliated with e4mc.

Java, Minecraft, mod loaders and mods are not part of Wavelauncher. The launcher downloads them from their official sources when the user asks for them.
