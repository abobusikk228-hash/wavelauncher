package main

import (
	"errors"
	"fmt"
	"os"
	"runtime"
	"sync"
	"syscall"
	"unsafe"
)

// Маленькое окно с полосой загрузки на чистом Win32: сторонних библиотек не нужно.

var errClosed = errors.New("окно закрыли")

var (
	user32   = syscall.NewLazyDLL("user32.dll")
	gdi32    = syscall.NewLazyDLL("gdi32.dll")
	comctl32 = syscall.NewLazyDLL("comctl32.dll")
	kernel32 = syscall.NewLazyDLL("kernel32.dll")

	messageBox       = user32.NewProc("MessageBoxW")
	registerClass    = user32.NewProc("RegisterClassExW")
	createWindow     = user32.NewProc("CreateWindowExW")
	defWindowProc    = user32.NewProc("DefWindowProcW")
	destroyWindow    = user32.NewProc("DestroyWindow")
	postQuit         = user32.NewProc("PostQuitMessage")
	postMessage      = user32.NewProc("PostMessageW")
	sendMessage      = user32.NewProc("SendMessageW")
	getMessage       = user32.NewProc("GetMessageW")
	translateMessage = user32.NewProc("TranslateMessage")
	dispatchMessage  = user32.NewProc("DispatchMessageW")
	setWindowText    = user32.NewProc("SetWindowTextW")
	getSystemMetrics = user32.NewProc("GetSystemMetrics")
	loadIcon         = user32.NewProc("LoadIconW")
	loadCursor       = user32.NewProc("LoadCursorW")
	getDpi           = user32.NewProc("GetDpiForSystem")
	createFont       = gdi32.NewProc("CreateFontW")
	initControls     = comctl32.NewProc("InitCommonControls")
	findWindow       = user32.NewProc("FindWindowExW")
	getWindowProcess = user32.NewProc("GetWindowThreadProcessId")
	getModule        = kernel32.NewProc("GetModuleHandleW")
	getCodePage      = kernel32.NewProc("GetACP")
	toCodePage       = kernel32.NewProc("WideCharToMultiByte")
	getShortPath     = kernel32.NewProc("GetShortPathNameW")
)

const (
	wmDestroy  = 0x0002
	wmClose    = 0x0010
	wmSetFont  = 0x0030
	wmUpdate   = 0x8001 // свои сообщения: обновить текст и закончить
	wmFinish   = 0x8002
	pbmSetPos  = 0x0402
	pbmSetMax  = 0x0406
	wsVisible  = 0x10000000
	wsChild    = 0x40000000
	wsDialog   = 0x00CA0000 // заголовок, системное меню, кнопка «свернуть»
	colorPanel = 16
)

type wndClass struct {
	size, style                        uint32
	proc                               uintptr
	clsExtra, wndExtra                 int32
	instance, icon, cursor, background uintptr
	menu, name                         *uint16
	iconSmall                          uintptr
}

type message struct {
	hwnd           uintptr
	id             uint32
	wparam, lparam uintptr
	time           uint32
	x, y           int32
	private        uint32
}

type progress struct {
	mu       sync.Mutex
	text     string
	part     float64
	isClosed bool
	hwnd     uintptr
}

func (p *progress) set(text string, part float64) {
	p.mu.Lock()
	p.text, p.part = text, part
	hwnd := p.hwnd
	p.mu.Unlock()
	if hwnd != 0 {
		postMessage.Call(hwnd, wmUpdate, 0, 0)
	}
}

func (p *progress) closed() bool {
	p.mu.Lock()
	defer p.mu.Unlock()
	return p.isClosed
}

func utf(s string) *uint16 {
	r, err := syscall.UTF16PtrFromString(s)
	if err != nil {
		r, _ = syscall.UTF16PtrFromString("?")
	}
	return r
}

// launcherVisible сообщает, открыл ли процесс pid окно лаунчера (так Java называет класс своих окон).
// Окна других процессов не в счёт: при обновлении прежний лаунчер закрывается не сразу.
func launcherVisible(pid int) bool {
	class, title := utf("SunAwtFrame"), utf("Wavelauncher")
	var h uintptr
	for {
		h, _, _ = findWindow.Call(0, h, uintptr(unsafe.Pointer(class)), uintptr(unsafe.Pointer(title)))
		if h == 0 {
			return false
		}
		var owner uint32
		getWindowProcess.Call(h, uintptr(unsafe.Pointer(&owner)))
		if int(owner) == pid {
			return true
		}
	}
}

// fits: можно ли записать путь в кодировке системы. Java принимает пути только в ней.
func fits(path string) bool {
	if cp, _, _ := getCodePage.Call(); cp == 65001 {
		return true
	}
	const noBestFit = 0x400
	var lost int32
	n, _, _ := toCodePage.Call(0, noBestFit, uintptr(unsafe.Pointer(utf(path))), ^uintptr(0), 0, 0, 0, uintptr(unsafe.Pointer(&lost)))
	return n != 0 && lost == 0
}

// plainPath заменяет путь коротким (C:\Users\D1A9~1\…), если Java не поймёт обычный:
// например, имя пользователя русское, а сама Windows английская.
func plainPath(path string) (string, error) {
	if fits(path) {
		return path, nil
	}
	if err := os.MkdirAll(path, 0o755); err != nil {
		return "", err
	}
	buf := make([]uint16, 1024)
	n, _, _ := getShortPath.Call(uintptr(unsafe.Pointer(utf(path))), uintptr(unsafe.Pointer(&buf[0])), uintptr(len(buf)))
	if n > 0 && int(n) < len(buf) {
		if short := syscall.UTF16ToString(buf[:n]); fits(short) {
			return short, nil
		}
	}
	return "", fmt.Errorf(tr("Java не сможет открыть папку %s: в её имени есть буквы, которых нет в кодировке этой Windows.\n\nПоложи Wavelauncher.exe в папку с латинским именем, например C:\\Games, и создай рядом с ним пустую папку wavelauncher-data. Всё будет храниться в ней."), path)
}

func showError(text string) {
	messageBox.Call(0, uintptr(unsafe.Pointer(utf(text))), uintptr(unsafe.Pointer(utf("Wavelauncher"))), 0x10)
}

// withProgress показывает окно, пока work не закончит или человек его не закроет.
func withProgress(work func(*progress) error) error {
	runtime.LockOSThread()
	defer runtime.UnlockOSThread()
	initControls.Call()
	p := &progress{}
	instance, _, _ := getModule.Call(0)
	icon, _, _ := loadIcon.Call(instance, 1)
	cursor, _, _ := loadCursor.Call(0, 32512)

	dpi := uintptr(96)
	if getDpi.Find() == nil {
		dpi, _, _ = getDpi.Call()
	}
	px := func(n int) uintptr { return uintptr(n) * dpi / 96 }

	var label, bar uintptr
	class := wndClass{instance: instance, icon: icon, iconSmall: icon, cursor: cursor, background: colorPanel, name: utf("WavelauncherSetup")}
	class.size = uint32(unsafe.Sizeof(class))
	class.proc = syscall.NewCallback(func(hwnd uintptr, id uint32, w, l uintptr) uintptr {
		switch id {
		case wmUpdate:
			p.mu.Lock()
			text, part := p.text, p.part
			p.mu.Unlock()
			setWindowText.Call(label, uintptr(unsafe.Pointer(utf(text))))
			sendMessage.Call(bar, pbmSetPos, uintptr(part*1000), 0)
			return 0
		case wmClose:
			p.mu.Lock()
			p.isClosed = true
			p.mu.Unlock()
			destroyWindow.Call(hwnd)
			return 0
		case wmFinish:
			destroyWindow.Call(hwnd)
			return 0
		case wmDestroy:
			postQuit.Call(0)
			return 0
		}
		r, _, _ := defWindowProc.Call(hwnd, uintptr(id), w, l)
		return r
	})
	registerClass.Call(uintptr(unsafe.Pointer(&class)))

	width, height := px(440), px(130)
	sw, _, _ := getSystemMetrics.Call(0)
	sh, _, _ := getSystemMetrics.Call(1)
	hwnd, _, err := createWindow.Call(0, uintptr(unsafe.Pointer(class.name)), uintptr(unsafe.Pointer(utf("Wavelauncher"))),
		wsDialog|wsVisible, (sw-width)/2, (sh-height)/2, width, height, 0, 0, instance, 0)
	if hwnd == 0 {
		return err
	}
	label, _, _ = createWindow.Call(0, uintptr(unsafe.Pointer(utf("STATIC"))), uintptr(unsafe.Pointer(utf(tr("Готовлю Java для лаунчера")))),
		wsChild|wsVisible, px(20), px(18), px(390), px(22), hwnd, 0, instance, 0)
	bar, _, _ = createWindow.Call(0, uintptr(unsafe.Pointer(utf("msctls_progress32"))), 0,
		wsChild|wsVisible, px(20), px(46), px(384), px(16), hwnd, 0, instance, 0)
	size := -int32(15 * dpi / 96)
	font, _, _ := createFont.Call(uintptr(size), 0, 0, 0, 400, 0, 0, 0, 1, 0, 0, 5, 0, uintptr(unsafe.Pointer(utf("Segoe UI"))))
	sendMessage.Call(label, wmSetFont, font, 1)
	sendMessage.Call(bar, pbmSetMax, 0, 1000)

	p.mu.Lock()
	p.hwnd = hwnd
	p.mu.Unlock()
	result := make(chan error, 1)
	go func() {
		result <- work(p)
		postMessage.Call(hwnd, wmFinish, 0, 0)
	}()
	var m message
	for {
		r, _, _ := getMessage.Call(uintptr(unsafe.Pointer(&m)), 0, 0, 0)
		if int32(r) <= 0 {
			break
		}
		translateMessage.Call(uintptr(unsafe.Pointer(&m)))
		dispatchMessage.Call(uintptr(unsafe.Pointer(&m)))
	}
	if p.closed() {
		return errClosed
	}
	return <-result
}
