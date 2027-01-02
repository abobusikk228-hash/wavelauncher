package main

import (
	"bytes"
	"crypto/sha256"
	"encoding/hex"
	"os"
	"path/filepath"
	"testing"
)

func TestNewer(t *testing.T) {
	for _, c := range []struct {
		a, b string
		want bool
	}{
		{"1.6.1", "1.6.0", true}, {"1.10.0", "1.9.9", true}, {"2.0", "1.9.9", true}, {"1.6.0.1", "1.6", true},
		{"1.6.0", "1.6.0", false}, {"1.6", "1.6.0", false}, {"1.5.9", "1.6.0", false}, {"", "1.6.0", false}, {"x", "1.6.0", false},
	} {
		if newer(c.a, c.b) != c.want {
			t.Errorf("newer(%q, %q) != %v", c.a, c.b, c.want)
		}
	}
}

func TestUpdateIsChecked(t *testing.T) {
	version = "1.6.0"
	dir := t.TempDir()
	put := func(name, text string) {
		if err := os.WriteFile(filepath.Join(dir, name), []byte(text), 0o644); err != nil {
			t.Fatal(err)
		}
	}
	sum := sha256.Sum256([]byte("new"))
	hash := hex.EncodeToString(sum[:])
	if readUpdate(dir) != nil {
		t.Error("обновления нет, а оно нашлось")
	}
	put("Wavelauncher-1.7.0.jar", "new")
	put("update.json", `{"version":"1.7.0","file":"Wavelauncher-1.7.0.jar","sha256":"`+hash+`"}`)
	if u := readUpdate(dir); u == nil || u.File != "Wavelauncher-1.7.0.jar" {
		t.Error("обновление не нашлось")
	}
	for name, text := range map[string]string{
		"прежняя версия":  `{"version":"1.5.0","file":"Wavelauncher-1.7.0.jar","sha256":"` + hash + `"}`,
		"та же версия":    `{"version":"1.6.0","file":"Wavelauncher-1.7.0.jar","sha256":"` + hash + `"}`,
		"чужая папка":     `{"version":"1.7.0","file":"../Wavelauncher-1.7.0.jar","sha256":"` + hash + `"}`,
		"нет файла":       `{"version":"1.7.0","file":"Wavelauncher-1.8.0.jar","sha256":"` + hash + `"}`,
		"не та сумма":     `{"version":"1.7.0","file":"Wavelauncher-1.7.0.jar","sha256":"00"}`,
		"обрезанный JSON": `{"version":"1.7.0","fi`,
	} {
		put("update.json", text)
		if readUpdate(dir) != nil {
			t.Errorf("%s: такое обновление открывать нельзя", name)
		}
	}
}

func TestUnpackRestoresTheLauncher(t *testing.T) {
	dir := t.TempDir()
	path, err := unpack(dir, nil)
	if err != nil {
		t.Fatal(err)
	}
	bad := append([]byte(nil), jar...)
	bad[len(bad)/2] ^= 1
	if err := os.WriteFile(path, bad, 0o644); err != nil {
		t.Fatal(err)
	}
	if again, err := unpack(dir, nil); err != nil || again != path {
		t.Fatal(again, err)
	}
	if got, _ := os.ReadFile(path); !bytes.Equal(got, jar) {
		t.Error("подменённый файл остался")
	}
}

func TestReason(t *testing.T) {
	log := filepath.Join(t.TempDir(), "start.log")
	for text, want := range map[string]string{
		"": "",
		"Picked up JAVA_TOOL_OPTIONS: -Da=b\r\nError: A JNI error has occurred\r\nException in thread \"main\" java.lang.UnsatisfiedLinkError: net.dll\r\n\tat a.b(C.java)\r\n": "Exception in thread \"main\" java.lang.UnsatisfiedLinkError: net.dll",
		"java.lang.StackOverflowError\r\n\tat java.base/a.b(C.java:1)\r\n\tat wave.core.Json.read(Json.java:26)\r\n\tat wave.core.Lang.t(Lang.java:58)\r\n":                     "java.lang.StackOverflowError\nwave.core.Json.read(Json.java:26)",
		"Error occurred during initialization of VM\nInitial heap size set to a larger value than the maximum heap size\n":                                                      "Error occurred during initialization of VM",
	} {
		if err := os.WriteFile(log, []byte(text), 0o644); err != nil {
			t.Fatal(err)
		}
		if got := reason(log); got != want {
			t.Errorf("reason(%q) = %q", text, got)
		}
	}
}
