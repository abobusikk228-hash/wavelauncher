// Wavelauncher.exe: ставит себе Java, если её ещё нет, и открывает лаунчер.
// Сам лаунчер (Wavelauncher.jar) лежит внутри этого файла, а его обновления в папке данных.
package main

import (
	"bytes"
	"crypto/sha1"
	_ "embed"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"os"
	"os/exec"
	"path/filepath"
	"strings"
	"sync"
	"sync/atomic"
	"time"
)

//go:embed Wavelauncher.jar
var jar []byte

const (
	javaIndex = "https://piston-meta.mojang.com/v1/products/java-runtime/2ec0cc96c44e5a76b9c8b7c39df7210883d12871/all.json"
	// Та же Java, что нужна свежему Minecraft: второй раз её качать не придётся
	component = "java-runtime-epsilon"
	threads   = 12
	issues    = "github.com/abobusikk228-hash/wavelauncher/issues"
)

// Клиент берёт прокси из переменных среды; срок ограничен только для ожидания ответа.
var client = &http.Client{Transport: &http.Transport{
	Proxy:                 http.ProxyFromEnvironment,
	ResponseHeaderTimeout: 30 * time.Second,
	TLSHandshakeTimeout:   20 * time.Second,
	MaxIdleConnsPerHost:   threads,
	ForceAttemptHTTP2:     true,
}}

type download struct {
	URL  string `json:"url"`
	Sha1 string `json:"sha1"`
	Size int64  `json:"size"`
}

func main() {
	chooseLanguage("")
	home, moved, err := dataDir()
	if err == nil {
		chooseLanguage(home)
		if moved {
			err = useOwnTemp(home)
		}
	}
	if err == nil {
		err = run(home)
	}
	if err != nil && !errors.Is(err, errClosed) {
		showError(err.Error())
		os.Exit(1)
	}
}

// dataDir возвращает папку данных. moved: обычная не подошла, и вместо неё взята папка с латинским именем.
func dataDir() (home string, moved bool, err error) {
	if exe, err := os.Executable(); err == nil {
		portable := filepath.Join(filepath.Dir(exe), "wavelauncher-data")
		if s, err := os.Stat(portable); err == nil && s.IsDir() {
			if !fits(portable) {
				return "", false, badPath(portable)
			}
			return portable, false, nil
		}
	}
	base := os.Getenv("APPDATA")
	if base == "" {
		return "", false, errors.New(tr("Windows не сообщила папку для данных программ (APPDATA)."))
	}
	usual := filepath.Join(base, "Wavelauncher")
	if fits(usual) {
		return usual, false, nil
	}
	// Имя пользователя русское, а сама Windows английская: из такой папки Java не откроет даже свои файлы.
	// Короткий путь (C:\Users\D1A9~1) не спасает, она сама превращает его обратно в длинный.
	home, err = privateDir()
	if err != nil {
		return "", false, fmt.Errorf("%w\n\n%v", badPath(usual), err)
	}
	// Прежние версии успели скачать Java в обычную папку, второй раз её качать незачем
	if java := filepath.Join(home, "java"); !exists(java) {
		os.Rename(filepath.Join(usual, "java"), java)
	}
	return home, true, nil
}

func badPath(path string) error {
	return fmt.Errorf(tr("Java не сможет открыть папку %s: в её имени есть буквы, которых нет в кодировке этой Windows.\n\nПоложи Wavelauncher.exe в папку с латинским именем, например C:\\Games, и создай рядом с ним пустую папку wavelauncher-data. Всё будет храниться в ней."), path)
}

// useOwnTemp: обычная временная папка тоже лежит в папке пользователя, а игра распаковывает туда свои библиотеки.
func useOwnTemp(home string) error {
	temp := filepath.Join(home, "temp")
	if err := os.MkdirAll(temp, 0o755); err != nil {
		return err
	}
	os.Setenv("TEMP", temp)
	os.Setenv("TMP", temp)
	return nil
}

func run(home string) error {
	dir := filepath.Join(home, "launcher")
	next := readUpdate(dir)
	program, err := unpack(dir, next)
	if err != nil {
		return fmt.Errorf(tr("Не получилось записать файлы лаунчера в %s.\n\n%v"), home, err)
	}
	java := filepath.Join(home, "java", component)
	javaw := filepath.Join(java, "bin", "javaw.exe")
	if !exists(javaw) || !exists(filepath.Join(java, ".installed")) {
		if err := withProgress(func(p *progress) error { return installJava(java, p) }); err != nil {
			if errors.Is(err, errClosed) {
				return err
			}
			return fmt.Errorf(tr("Не получилось скачать Java, без неё лаунчер не откроется.\nПроверь интернет и запусти его ещё раз.\n\n%v"), err)
		}
	}
	failed := ""
	if next != nil {
		if open(javaw, home, filepath.Join(dir, next.File), "") == nil {
			return nil
		}
		// Новая версия не открылась. Прежняя скажет об этом и больше её не предложит
		failed = next.Version
	}
	err = open(javaw, home, program, failed)
	var c crash
	if errors.As(err, &c) {
		// Повреждённую Java проверим и докачаем при следующем запуске
		os.Remove(filepath.Join(java, ".installed"))
		return fmt.Errorf(tr("Лаунчер закрылся сразу после запуска. Открой его ещё раз: файлы Java проверятся заново.\nЕсли это окно появится снова, пришли его снимок сюда: %s\n\n%v"), issues, c.error)
	}
	return err
}

// crash: лаунчер закрылся раньше, чем показал окно.
type crash struct{ error }

// open запускает лаунчер и ждёт его окна. failed: версия, которая перед этим не открылась.
func open(javaw, home, program, failed string) error {
	args := append([]string{"-Xmx512m", "-Dwave.home=" + home, "-jar", program}, os.Args[1:]...)
	cmd := exec.Command(javaw, args...)
	cmd.Dir = home
	// Путь к себе передаём через среду: в параметрах Java теряет буквы не из кодировки Windows
	exe, _ := os.Executable()
	// _JAVA_OPTIONS советуют для старых лаунчеров: чужой объём памяти из неё не даст Java запуститься
	os.Unsetenv("_JAVA_OPTIONS")
	cmd.Env = append(os.Environ(), "WAVE_EXE="+exe, "WAVE_FAILED="+failed)
	log := filepath.Join(home, "launcher", "start.log")
	if f, err := os.Create(log); err == nil {
		defer f.Close()
		cmd.Stderr = f
	}
	if err := cmd.Start(); err != nil {
		return fmt.Errorf(tr("Java не запустилась.\n\n%v"), err)
	}
	if len(os.Args) > 1 {
		return nil
	}
	// Пока окна лаунчера нет, следим за Java: если она упадёт, человек должен узнать почему
	done := make(chan error, 1)
	go func() { done <- cmd.Wait() }()
	for end := time.Now().Add(time.Minute); time.Now().Before(end) && !launcherVisible(cmd.Process.Pid); {
		select {
		case err := <-done:
			// Закрыться до появления окна лаунчер может только из-за поломки, даже если Java ошибки не назвала
			if err == nil {
				err = errors.New("exit status 0")
			}
			if why := reason(log); why != "" {
				err = fmt.Errorf("%s\n(%w)", why, err)
			}
			return crash{err}
		case <-time.After(200 * time.Millisecond):
		}
	}
	return nil
}

// reason достаёт из вывода Java строку с причиной поломки и место в самом лаунчере, где она случилась.
func reason(log string) string {
	data, _ := os.ReadFile(log)
	why := cause(string(data))
	if _, trace, ok := strings.Cut(string(data), "\tat wave."); ok && why != "" {
		place, _, _ := strings.Cut(trace, "\n")
		why += "\nwave." + strings.TrimSpace(place)
	}
	return why
}

func cause(text string) string {
	first := ""
	for _, line := range strings.Split(text, "\n") {
		line = strings.TrimSpace(line)
		if line == "" || strings.HasPrefix(line, "Picked up ") {
			continue
		}
		if r := []rune(line); len(r) > 300 {
			line = string(r[:300]) + "…"
		}
		if strings.Contains(line, "Exception") || strings.Contains(line, "Error:") && first != "" {
			return line
		}
		if first == "" {
			first = line
		}
	}
	return first
}

func exists(p string) bool {
	_, err := os.Stat(p)
	return err == nil
}

// unpack кладёт вшитый лаунчер рядом с данными и убирает прежние версии, кроме скачанной новой.
func unpack(dir string, next *update) (string, error) {
	sum := sha1.Sum(jar)
	name := "Wavelauncher-" + hex.EncodeToString(sum[:4]) + ".jar"
	path := filepath.Join(dir, name)
	if err := os.MkdirAll(dir, 0o755); err != nil {
		return "", err
	}
	// Сверяем всё содержимое: файл могли и подменить
	if old, err := os.ReadFile(path); err != nil || !bytes.Equal(old, jar) {
		tmp := path + ".tmp"
		if err := os.WriteFile(tmp, jar, 0o644); err != nil {
			return "", err
		}
		if err := os.Rename(tmp, path); err != nil {
			return "", err
		}
	}
	old, _ := filepath.Glob(filepath.Join(dir, "Wavelauncher-*.jar"))
	for _, f := range old {
		if filepath.Base(f) != name && (next == nil || filepath.Base(f) != next.File) {
			os.Remove(f) // открытый сейчас файл Windows удалить не даст, это не страшно
		}
	}
	return path, nil
}

func getJSON(url string, into any) error {
	var last error
	for i := 0; i < 4; i++ {
		if i > 0 {
			time.Sleep(time.Second << (i - 1))
		}
		r, err := client.Get(url)
		if err != nil {
			last = err
			continue
		}
		body, err := io.ReadAll(io.LimitReader(r.Body, 32<<20))
		r.Body.Close()
		if err == nil && r.StatusCode != http.StatusOK {
			err = fmt.Errorf(tr("сервер ответил: %s"), r.Status)
		}
		if err == nil {
			return json.Unmarshal(body, into)
		}
		last = err
	}
	return last
}

func installJava(dir string, p *progress) error {
	p.set(tr("Готовлю Java для лаунчера"), 0)
	var all map[string]map[string][]struct {
		Manifest download `json:"manifest"`
		Version  struct {
			Name string `json:"name"`
		} `json:"version"`
	}
	if err := getJSON(javaIndex, &all); err != nil {
		return err
	}
	list := all["windows-x64"][component]
	if len(list) == 0 {
		return errors.New(tr("Mojang не отдаёт нужную версию Java."))
	}
	var manifest struct {
		Files map[string]struct {
			Type      string `json:"type"`
			Downloads struct {
				Raw download `json:"raw"`
			} `json:"downloads"`
		} `json:"files"`
	}
	if err := getJSON(list[0].Manifest.URL, &manifest); err != nil {
		return err
	}

	type job struct {
		path string
		d    download
	}
	var jobs []job
	var total int64
	for name, f := range manifest.Files {
		if !filepath.IsLocal(filepath.FromSlash(name)) {
			return fmt.Errorf(tr("недопустимое имя файла: %s"), name)
		}
		path := filepath.Join(dir, filepath.FromSlash(name))
		switch f.Type {
		case "directory":
			if err := os.MkdirAll(path, 0o755); err != nil {
				return err
			}
		case "file":
			jobs = append(jobs, job{path, f.Downloads.Raw})
			total += f.Downloads.Raw.Size
		}
	}
	var done atomic.Int64
	var failed atomic.Pointer[error]
	queue := make(chan job)
	var wg sync.WaitGroup
	for i := 0; i < threads; i++ {
		wg.Add(1)
		go func() {
			defer wg.Done()
			for j := range queue {
				if failed.Load() != nil || p.closed() {
					continue
				}
				if err := fetch(j.path, j.d); err != nil {
					failed.CompareAndSwap(nil, &err)
					continue
				}
				n := done.Add(j.d.Size)
				p.set(fmt.Sprintf(tr("Скачиваю Java для лаунчера: %d из %d МБ"), n>>20, total>>20), float64(n)/float64(total))
			}
		}()
	}
	for _, j := range jobs {
		queue <- j
	}
	close(queue)
	wg.Wait()
	if p.closed() {
		return errClosed
	}
	if e := failed.Load(); e != nil {
		return *e
	}
	return os.WriteFile(filepath.Join(dir, ".installed"), []byte(list[0].Version.Name), 0o644)
}

func sumOf(path string) string {
	f, err := os.Open(path)
	if err != nil {
		return ""
	}
	defer f.Close()
	h := sha1.New()
	if _, err := io.Copy(h, f); err != nil {
		return ""
	}
	return hex.EncodeToString(h.Sum(nil))
}

func fetch(path string, d download) error {
	if s, err := os.Stat(path); err == nil && s.Size() == d.Size && strings.EqualFold(sumOf(path), d.Sha1) {
		return nil
	}
	if err := os.MkdirAll(filepath.Dir(path), 0o755); err != nil {
		return err
	}
	var last error
	for i := 0; i < 4; i++ {
		if i > 0 {
			time.Sleep(time.Second << (i - 1))
		}
		if last = once(path, d); last == nil {
			return nil
		}
	}
	return fmt.Errorf("%s: %w", filepath.Base(path), last)
}

func once(path string, d download) error {
	r, err := client.Get(d.URL)
	if err != nil {
		return err
	}
	defer r.Body.Close()
	if r.StatusCode != http.StatusOK {
		return fmt.Errorf(tr("сервер ответил: %s"), r.Status)
	}
	tmp, err := os.CreateTemp(filepath.Dir(path), ".dl")
	if err != nil {
		return err
	}
	defer os.Remove(tmp.Name())
	// Соединение, по которому полминуты ничего не идёт, закрываем и пробуем снова
	idle := time.AfterFunc(30*time.Second, func() { r.Body.Close() })
	defer idle.Stop()
	h := sha1.New()
	buf := make([]byte, 64<<10)
	for {
		n, err := r.Body.Read(buf)
		if n > 0 {
			idle.Reset(30 * time.Second)
			h.Write(buf[:n])
			if _, werr := tmp.Write(buf[:n]); werr != nil {
				tmp.Close()
				return werr
			}
		}
		if err == io.EOF {
			break
		}
		if err != nil {
			tmp.Close()
			return err
		}
	}
	if err := tmp.Close(); err != nil {
		return err
	}
	if !strings.EqualFold(hex.EncodeToString(h.Sum(nil)), d.Sha1) {
		return errors.New(tr("файл пришёл повреждённым"))
	}
	return os.Rename(tmp.Name(), path)
}
