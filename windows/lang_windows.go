package main

import (
	"encoding/json"
	"os"
	"path/filepath"
)

// Язык тот же, что выбран в лаунчере, а до первого выбора язык самой Windows.
var lang = 1

var getUILanguage = kernel32.NewProc("GetUserDefaultUILanguage")

// Порядок переводов: английский, украинский, немецкий, испанский.
var words = map[string][4]string{
	"Windows не сообщила папку для данных программ (APPDATA).": {
		"Windows did not report the folder for program data (APPDATA).",
		"Windows не повідомила папку для даних програм (APPDATA).",
		"Windows hat den Ordner für Programmdaten nicht genannt (APPDATA).",
		"Windows no indicó la carpeta de datos de programas (APPDATA)."},
	"Не получилось записать файлы лаунчера в %s.\n\n%v": {
		"Could not write the launcher files to %s.\n\n%v",
		"Не вдалося записати файли лаунчера в %s.\n\n%v",
		"Die Launcher-Dateien konnten nicht nach %s geschrieben werden.\n\n%v",
		"No se pudieron guardar los archivos del lanzador en %s.\n\n%v"},
	"Не получилось скачать Java, без неё лаунчер не откроется.\nПроверь интернет и запусти его ещё раз.\n\n%v": {
		"Could not download Java, the launcher cannot open without it.\nCheck your internet connection and start it again.\n\n%v",
		"Не вдалося завантажити Java, без неї лаунчер не відкриється.\nПеревір інтернет і запусти його ще раз.\n\n%v",
		"Java konnte nicht geladen werden, ohne Java startet der Launcher nicht.\nPrüfe die Internetverbindung und starte ihn noch einmal.\n\n%v",
		"No se pudo descargar Java y sin él el lanzador no se abre.\nRevisa la conexión a internet e inícialo otra vez.\n\n%v"},
	"Java не запустилась.\n\n%v": {
		"Java did not start.\n\n%v",
		"Java не запустилася.\n\n%v",
		"Java ist nicht gestartet.\n\n%v",
		"Java no se inició.\n\n%v"},
	"Лаунчер закрылся сразу после запуска. Открой его ещё раз: файлы Java проверятся заново.\nЕсли это окно появится снова, пришли его снимок сюда: %s\n\n%v": {
		"The launcher closed right after starting. Open it again: the Java files will be checked anew.\nIf this window appears again, send a screenshot of it here: %s\n\n%v",
		"Лаунчер закрився одразу після запуску. Відкрий його ще раз: файли Java перевіряться заново.\nЯкщо це вікно з’явиться знову, надішли його знімок сюди: %s\n\n%v",
		"Der Launcher hat sich gleich nach dem Start geschlossen. Öffne ihn noch einmal: Die Java-Dateien werden neu geprüft.\nErscheint dieses Fenster wieder, schick einen Screenshot davon hierher: %s\n\n%v",
		"El lanzador se cerró justo después de iniciarse. Ábrelo otra vez: se volverán a comprobar los archivos de Java.\nSi esta ventana aparece de nuevo, envía una captura aquí: %s\n\n%v"},
	"сервер ответил: %s": {
		"the server answered: %s",
		"сервер відповів: %s",
		"Antwort des Servers: %s",
		"el servidor respondió: %s"},
	"Готовлю Java для лаунчера": {
		"Preparing Java for the launcher",
		"Готую Java для лаунчера",
		"Java für den Launcher wird vorbereitet",
		"Preparando Java para el lanzador"},
	"Mojang не отдаёт нужную версию Java.": {
		"Mojang does not provide the needed Java version.",
		"Mojang не віддає потрібну версію Java.",
		"Mojang liefert die benötigte Java-Version nicht.",
		"Mojang no ofrece la versión de Java necesaria."},
	"недопустимое имя файла: %s": {
		"invalid file name: %s",
		"неприпустиме ім’я файлу: %s",
		"unzulässiger Dateiname: %s",
		"nombre de archivo no válido: %s"},
	"Скачиваю Java для лаунчера: %d из %d МБ": {
		"Downloading Java for the launcher: %d of %d MB",
		"Завантажую Java для лаунчера: %d із %d МБ",
		"Java für den Launcher wird geladen: %d von %d MB",
		"Descargando Java para el lanzador: %d de %d MB"},
	"файл пришёл повреждённым": {
		"the file arrived damaged",
		"файл прийшов пошкодженим",
		"die Datei kam beschädigt an",
		"el archivo llegó dañado"},
	"Java не сможет открыть папку %s: в её имени есть буквы, которых нет в кодировке этой Windows.\n\nПоложи Wavelauncher.exe в папку с латинским именем, например C:\\Games, и создай рядом с ним пустую папку wavelauncher-data. Всё будет храниться в ней.": {
		"Java cannot open the folder %s: its name has letters that this Windows encoding does not have.\n\nPut Wavelauncher.exe into a folder with a Latin name, for example C:\\Games, and create an empty folder wavelauncher-data next to it. Everything will be kept there.",
		"Java не зможе відкрити папку %s: у її назві є літери, яких немає в кодуванні цієї Windows.\n\nПоклади Wavelauncher.exe у папку з латинською назвою, наприклад C:\\Games, і створи поруч порожню папку wavelauncher-data. Усе зберігатиметься в ній.",
		"Java kann den Ordner %s nicht öffnen: Sein Name enthält Buchstaben, die es in der Kodierung dieses Windows nicht gibt.\n\nLege Wavelauncher.exe in einen Ordner mit lateinischem Namen, zum Beispiel C:\\Games, und erstelle daneben einen leeren Ordner wavelauncher-data. Dort wird alles gespeichert.",
		"Java no puede abrir la carpeta %s: su nombre tiene letras que no existen en la codificación de este Windows.\n\nPon Wavelauncher.exe en una carpeta con nombre latino, por ejemplo C:\\Games, y crea al lado una carpeta vacía wavelauncher-data. Todo se guardará allí."},
}

func chooseLanguage(home string) {
	var settings struct {
		Language string `json:"language"`
	}
	if home != "" {
		if b, err := os.ReadFile(filepath.Join(home, "settings.json")); err == nil {
			json.Unmarshal(b, &settings)
		}
	}
	code := settings.Language
	if code == "" {
		id, _, _ := getUILanguage.Call()
		switch id & 0x3ff {
		case 0x19, 0x23, 0x28, 0x3f, 0x40, 0x43: // русский, белорусский, таджикский, казахский, киргизский, узбекский
			code = "ru"
		case 0x22:
			code = "uk"
		case 0x07:
			code = "de"
		case 0x0a:
			code = "es"
		}
	}
	switch code {
	case "ru":
		lang = 0
	case "uk":
		lang = 2
	case "de":
		lang = 3
	case "es":
		lang = 4
	default:
		lang = 1
	}
}

func tr(text string) string {
	if w, ok := words[text]; ok && lang > 0 {
		return w[lang-1]
	}
	return text
}
