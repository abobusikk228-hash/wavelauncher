# Privacy policy

[По-русски](#политика-конфиденциальности)

Wavelauncher has no servers of its own. It collects no statistics, sends no telemetry and shows no advertising. It connects only to the services needed for what you do in it and to GitHub for its own updates:

| Service | When | What is sent |
| --- | --- | --- |
| GitHub (`github.com`) | on start, to see whether there is a new version of the launcher (can be turned off in the settings), and when you update it | requests for the release description and the file |
| Mojang (`mojang.com`, `minecraft.net`) | choosing, installing and starting the game, installing Java | requests for the files |
| Fabric, Quilt, NeoForge, Forge | installing a mod loader | the game and loader version |
| Modrinth (`modrinth.com`) | searching, installing, checking and updating mods and other content, looking for servers in the catalog | search text, project IDs and checksums of the mod files in the instance; for servers also the filters, including your language |
| Minecraft servers from your lists | only while the **Servers** page is open, and when you join | the same question the game itself asks in its server list |
| e4mc (`e4mc.link`) | only if you invite a friend **to your world** or open such an invitation | everything your and your friend's games say to each other while you play goes through the e4mc relay; your IP address |
| Microsoft, Xbox Live, `minecraftservices.com` | only if you sign in with Microsoft | the sign-in data; the skin image, if you put on a skin |
| VirusTotal (`virustotal.com`) | only when you press **What other antiviruses say**: the page opens in your browser | the SHA-1 checksum of the file, without the file itself |
| Ely.by, LittleSkin or another login server you choose | only if you sign in there | login and password once at sign-in, then the sign-in key |
| TLauncher (`tlauncher.org`) | when you add a nickname from TLauncher, and while you play with it | the nickname |
| Ely.by, LittleSkin (`littleskin.cn`, China) | only when you open the catalog of ready skins; LittleSkin only after you choose it there | the search words, the topic and the page number |
| Ely.by, TLauncher (`tlauncher.org`), Mojang | while you play, to find the skins of players for whom the server sent none (can be turned off in the settings), when you press **Who sees my skin** and when you look for a skin by nickname | the nicknames of these players, including yours |

As with any connection, these services see your IP address. Requests from the launcher carry the name and version `Wavelauncher/<version>`. The services process data under their own privacy policies.

**On your computer.** Accounts are stored in `accounts.json` in the data folder: nickname, profile ID and sign-in key, without the password. On Windows the key is encrypted by the system. Do not share this file. To remove an account, delete it in the launcher.

**Virus check.** The launcher checks files on your computer and sends them nowhere. On Windows it also asks Microsoft Defender to scan them, which works by your Windows settings. The data folder keeps the checksums of the files you trust and a list of files that were already checked.

**Invitations.** The code made by **Invite a friend** is not sent anywhere by the launcher: you copy it and pass it on yourself. It holds the name of the instance, the game version, the list of mods and the server address, and anyone who has the code can read them. Your nickname and your accounts are not in it.

**Playing in your world with a friend.** The launcher connects to a relay of the free [e4mc](https://e4mc.link) service and gets a temporary address. Your friend's game connects to it, and the relay passes the data to your computer, so your friend does not learn your IP address and you do not learn theirs, but the relay sees both. The relay does not encrypt the part between it and your friend: chat and nicknames can be read on the way, as on any server that does not check the license. The address disappears when you close the launcher or press **Stop letting friends in**.

**The game and mods.** Minecraft, mods and the servers you join are separate programs and services. This policy does not cover them.

The launcher transfers nothing to other networked systems apart from the requests listed above.

# Политика конфиденциальности

У Wavelauncher нет своих серверов. Он не собирает статистику, ничего не отправляет разработчикам и не показывает рекламу. Лаунчер обращается только к тем службам, которые нужны для твоих действий, и к GitHub за своими обновлениями:

| Служба | Когда | Что отправляется |
| --- | --- | --- |
| GitHub (`github.com`) | при запуске, чтобы узнать, нет ли новой версии лаунчера (выключается в настройках), и при обновлении | запросы описания выпуска и файла |
| Mojang (`mojang.com`, `minecraft.net`) | выбор, установка и запуск игры, установка Java | запросы файлов |
| Fabric, Quilt, NeoForge, Forge | установка загрузчика модов | версия игры и загрузчика |
| Modrinth (`modrinth.com`) | поиск, установка, проверка и обновление модов и другого содержимого, поиск серверов в каталоге | текст поиска, номера проектов и контрольные суммы файлов модов из сборки; для серверов ещё и фильтры, в том числе твой язык |
| Серверы Minecraft из твоих списков | только пока открыта страница «Серверы» и когда ты на них заходишь | тот же вопрос, который задаёт сама игра в своём списке серверов |
| e4mc (`e4mc.link`) | только если ты зовёшь друга **в свой мир** или открываешь такое приглашение | через узел e4mc идёт всё, что ваши игры говорят друг другу, пока вы играете; твой IP-адрес |
| Microsoft, Xbox Live, `minecraftservices.com` | только при входе через Microsoft | данные входа; картинка скина, если ты его надеваешь |
| VirusTotal (`virustotal.com`) | только по кнопке «Что скажут другие антивирусы»: страница открывается в твоём браузере | контрольная сумма SHA-1 файла, без самого файла |
| Ely.by, LittleSkin или другой сервер входа, который ты выберешь | только при входе туда | логин и пароль один раз при входе, потом ключ входа |
| TLauncher (`tlauncher.org`) | когда добавляешь ник из TLauncher и пока играешь с ним | ник |
| Ely.by, LittleSkin (`littleskin.cn`, Китай) | только когда открыт каталог готовых скинов, а LittleSkin только после того, как ты выберешь его там | слова поиска, тема и номер страницы |
| Ely.by, TLauncher (`tlauncher.org`), Mojang | во время игры, чтобы найти скины игроков, о которых сервер ничего не сообщил (выключается в настройках), по кнопке «Кто видит мой скин» и при поиске скина по нику | ники этих игроков, в том числе твой |

Как и при любом соединении, эти службы видят твой IP-адрес. В запросах лаунчер называет себя `Wavelauncher/<версия>`. Данные службы обрабатывают по своим правилам.

**На твоём компьютере.** Аккаунты лежат в файле `accounts.json` в папке данных: ник, номер профиля и ключ входа, без пароля. На Windows ключ зашифрован системой. Никому не отправляй этот файл. Чтобы убрать аккаунт, удали его в лаунчере.

**Проверка на вирусы.** Лаунчер проверяет файлы на твоём компьютере и никуда их не отправляет. В Windows он просит проверить их ещё и Microsoft Defender, а тот работает по настройкам твоей Windows. В папке данных остаются контрольные суммы файлов, которым ты доверяешь, и список уже проверенных.

**Приглашения.** Код из «Позвать друга» лаунчер никуда не отправляет: ты копируешь его и передаёшь сам. В нём есть название сборки, версия игры, список модов и адрес сервера, и прочитать их может любой, у кого есть код. Ника и аккаунтов в нём нет.

**Игра с другом в твоём мире.** Лаунчер подключается к узлу бесплатной службы [e4mc](https://e4mc.link) и получает временный адрес. Игра друга заходит на него, а узел передаёт всё на твой компьютер. Поэтому друг не узнаёт твой IP-адрес, а ты его, но узел видит оба. Часть пути от друга до узла не зашифрована: чат и ники можно прочитать по дороге, как и на любом сервере без проверки лицензии. Адрес пропадает, когда ты закрываешь лаунчер или нажимаешь «Больше не пускать друзей».

**Игра и моды.** Minecraft, моды и серверы, на которые ты заходишь, это отдельные программы и службы. Эта политика на них не распространяется.
