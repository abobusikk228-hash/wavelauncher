# Безопасность

[English below](#security)

Исправления получает последняя версия лаунчера. Она обновляется сама, а `Wavelauncher.exe` стоит иногда скачивать заново со страницы [выпусков](https://github.com/abobusikk228-hash/wavelauncher/releases/latest): сам он не меняется.

## Нашли дыру?

Не описывайте её в открытом обсуждении, пока она не закрыта. Если на вкладке [Security](https://github.com/abobusikk228-hash/wavelauncher/security) есть кнопка «Report a vulnerability», напишите туда. Если её нет, создайте [issue](https://github.com/abobusikk228-hash/wavelauncher/issues/new) с одной строкой «нашёл проблему с безопасностью», без подробностей, и мы договоримся, как их передать.

## Как лаунчер защищён

- **Пароли** уходят только на тот сервер, где вы входите, и нигде не сохраняются. Для TLauncher пароль не спрашивается совсем. Ключи входа на Windows зашифрованы средствами самой Windows, если лаунчер открыт через `Wavelauncher.exe`. На Linux и macOS файл с ними открыт только вам.
- **Обновления** берутся только из выпусков этого репозитория, и перед установкой сверяется их контрольная сумма.
- **Моды, сборки, шейдеры и наборы ресурсов** проверяются на вирусы при скачивании и перед игрой. Это не гарантия: мод остаётся программой, и новый вирус проверка может не узнать.
- **Старые версии игры** защищены от Log4Shell, даже если Forge отключил защиту Mojang.
- **Сборка** идёт на серверах GitHub. Контрольные суммы всех библиотек записаны в `gradle/verification-metadata.xml`, код проверяет CodeQL, а происхождение файлов можно проверить: `gh attestation verify Wavelauncher.exe --repo abobusikk228-hash/wavelauncher`.

## Что от лаунчера не зависит

- Код приглашения впускает в ваш мир любого, у кого он есть. Отправляйте его только друзьям.
- В мире, открытом для игроков без лицензии, можно войти под чужим ником.
- Соединение с другом идёт через узлы [e4mc](https://e4mc.link), их держат другие люди.

# Security

The latest version gets the fixes. The launcher updates itself, but `Wavelauncher.exe` does not change, so download it again from the [releases](https://github.com/abobusikk228-hash/wavelauncher/releases/latest) page from time to time.

**Found a hole?** Please do not describe it in public until it is closed. Use “Report a vulnerability” on the [Security](https://github.com/abobusikk228-hash/wavelauncher/security) tab. If the button is not there, open an [issue](https://github.com/abobusikk228-hash/wavelauncher/issues/new) that only says you have found a security problem, without details, and we will agree on how to pass them on.
