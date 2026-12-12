package main

import (
	_ "embed"
	webview "github.com/jchv/go-webview2"
	"net/url"
	"os"
	"path/filepath"
	"runtime"
	"syscall"
	"unsafe"
)

//go:embed index.html
var app []byte

func problem() {
	text, _ := syscall.UTF16PtrFromString("SceneKit을 열 수 없습니다. Microsoft Edge WebView2 Runtime과 사용자 폴더 접근 권한을 확인하세요.")
	title, _ := syscall.UTF16PtrFromString("SceneKit")
	syscall.NewLazyDLL("user32.dll").NewProc("MessageBoxW").Call(0, uintptr(unsafe.Pointer(text)), uintptr(unsafe.Pointer(title)), 16)
}
func main() {
	runtime.LockOSThread()
	// The local document gives WebView2 a secure context for SHA-256.
	dir, err := os.MkdirTemp("", "SceneKit-")
	if err != nil {
		problem()
		return
	}
	defer os.RemoveAll(dir)
	path := filepath.Join(dir, "index.html")
	if err = os.WriteFile(path, app, 0600); err != nil {
		problem()
		return
	}
	cache, err := os.UserCacheDir()
	if err != nil {
		problem()
		return
	}
	view := webview.NewWithOptions(webview.WebViewOptions{DataPath: filepath.Join(cache, "SceneKit", "WebView2"), AutoFocus: true, WindowOptions: webview.WindowOptions{Title: "SceneKit 5.1  ·  k7m.kr", Width: 1180, Height: 790, Center: true}})
	if view == nil {
		problem()
		return
	}
	defer view.Destroy()
	u := url.URL{Scheme: "file", Path: "/" + filepath.ToSlash(path)}
	view.Navigate(u.String())
	view.Run()
}
