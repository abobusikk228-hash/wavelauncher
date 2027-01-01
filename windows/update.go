package main

import (
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"os"
	"path/filepath"
	"strconv"
	"strings"
)

// Номер вшитого лаунчера, его вписывает build.sh.
var version = "0"

// Новая версия лаунчера. Её скачивает сам лаунчер (Updater.java), а здесь она только открывается.
type update struct {
	Version string `json:"version"`
	File    string `json:"file"`
	Sha256  string `json:"sha256"`
}

// readUpdate возвращает скачанную версию, если она новее вшитой и файл цел.
func readUpdate(dir string) *update {
	data, err := os.ReadFile(filepath.Join(dir, "update.json"))
	if err != nil {
		return nil
	}
	var u update
	if json.Unmarshal(data, &u) != nil || !newer(u.Version, version) || u.File != filepath.Base(u.File) || !filepath.IsLocal(u.File) {
		return nil
	}
	body, err := os.ReadFile(filepath.Join(dir, u.File))
	if err != nil {
		return nil
	}
	sum := sha256.Sum256(body)
	if !strings.EqualFold(hex.EncodeToString(sum[:]), u.Sha256) {
		return nil
	}
	return &u
}

// newer: a больше b, числа между точками сравниваются как числа (1.10 новее 1.9).
func newer(a, b string) bool {
	x, y := strings.Split(a, "."), strings.Split(b, ".")
	for i := 0; i < len(x) || i < len(y); i++ {
		p, q := 0, 0
		var err error
		if i < len(x) {
			if p, err = strconv.Atoi(x[i]); err != nil {
				return false
			}
		}
		if i < len(y) {
			if q, err = strconv.Atoi(y[i]); err != nil {
				return false
			}
		}
		if p != q {
			return p > q
		}
	}
	return false
}
