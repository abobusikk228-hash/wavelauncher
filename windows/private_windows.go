package main

import (
	"crypto/sha256"
	"encoding/hex"
	"errors"
	"fmt"
	"os"
	"path/filepath"
	"syscall"
	"unsafe"
)

var (
	advapi32       = syscall.NewLazyDLL("advapi32.dll")
	parseSecurity  = advapi32.NewProc("ConvertStringSecurityDescriptorToSecurityDescriptorW")
	readSecurity   = advapi32.NewProc("GetNamedSecurityInfoW")
	localFree      = kernel32.NewProc("LocalFree")
	errForeignHome = errors.New("the folder belongs to another user")
)

// privateDir создаёт в общей папке Windows (C:\ProgramData) папку с латинским именем,
// в которую могут зайти только этот пользователь и администраторы: в ней лежат вход в аккаунт и миры.
func privateDir() (string, error) {
	base := os.Getenv("ProgramData")
	if base == "" {
		return "", errors.New("ProgramData")
	}
	user, err := userID()
	if err != nil {
		return "", err
	}
	sum := sha256.Sum256([]byte(user))
	path := filepath.Join(base, "Wavelauncher-"+hex.EncodeToString(sum[:4]))

	rules := fmt.Sprintf("O:%[1]sD:P(A;OICI;FA;;;%[1]s)(A;OICI;FA;;;SY)(A;OICI;FA;;;BA)", user)
	attr := syscall.SecurityAttributes{}
	attr.Length = uint32(unsafe.Sizeof(attr))
	if ok, _, err := parseSecurity.Call(uintptr(unsafe.Pointer(utf(rules))), 1, uintptr(unsafe.Pointer(&attr.SecurityDescriptor)), 0); ok == 0 {
		return "", err
	}
	defer localFree.Call(attr.SecurityDescriptor)
	err = syscall.CreateDirectory(utf(path), &attr)
	if err == nil {
		return path, nil
	}
	if !errors.Is(err, syscall.ERROR_ALREADY_EXISTS) {
		return "", &os.PathError{Op: "mkdir", Path: path, Err: err}
	}
	// Папку с таким именем мог заранее положить другой пользователь компьютера, чтобы подсунуть свои файлы
	owner, err := ownerOf(path)
	if err == nil && owner != user {
		err = errForeignHome
	}
	if err != nil {
		return "", &os.PathError{Op: "open", Path: path, Err: err}
	}
	return path, nil
}

// userID возвращает постоянный номер пользователя Windows (S-1-5-21-…).
func userID() (string, error) {
	token, err := syscall.OpenCurrentProcessToken()
	if err != nil {
		return "", err
	}
	defer token.Close()
	u, err := token.GetTokenUser()
	if err != nil {
		return "", err
	}
	return u.User.Sid.String()
}

func ownerOf(path string) (string, error) {
	const file, owner = 1, 1 // SE_FILE_OBJECT, OWNER_SECURITY_INFORMATION
	var sid *syscall.SID
	var security uintptr
	if code, _, _ := readSecurity.Call(uintptr(unsafe.Pointer(utf(path))), file, owner,
		uintptr(unsafe.Pointer(&sid)), 0, 0, 0, uintptr(unsafe.Pointer(&security))); code != 0 {
		return "", syscall.Errno(code)
	}
	defer localFree.Call(security)
	return sid.String()
}
