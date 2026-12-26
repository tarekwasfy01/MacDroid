// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (c) 2026 Tarek Wasfy
// The worker must be started by the owner inside the booted macOS guest.
package main

import (
	"bytes"
	"context"
	"crypto/rand"
	"crypto/subtle"
	"encoding/base64"
	"encoding/json"
	"flag"
	"fmt"
	"io"
	"log"
	"net"
	"net/http"
	"os"
	"os/exec"
	"os/signal"
	"path/filepath"
	"strings"
	"syscall"
	"time"
)

type worker struct {
	token      string
	executable string
	directory  string
	slot       chan struct{}
	bootstrap  bool
}

type event struct {
	Data      string `json:"data,omitempty"`
	Exit      *int   `json:"exit,omitempty"`
	Error     string `json:"error,omitempty"`
	Heartbeat bool   `json:"heartbeat,omitempty"`
}

// Older Android clients can use the same verified Metal fallback. Preserve
// explicit toolchain choices and leave non-build commands unchanged.
func matchingMetalArgs(args []string, root string) []string {
	build := false
	for _, arg := range args {
		if arg == "-toolchain" {
			return args
		}
		if arg == "build" || arg == "archive" {
			build = true
		}
	}
	if !build {
		return args
	}
	id := "com.apple.dt.toolchain.Metal.32023.925.10"
	toolchain := filepath.Join(root, "Users/darwin/Library/Developer/Toolchains/Metal.xctoolchain")
	info, err := os.ReadFile(filepath.Join(toolchain, "ToolchainInfo.plist"))
	if err != nil || len(info) > 65536 || !bytes.Contains(info, []byte(id)) {
		return args
	}
	version, err := os.ReadFile(filepath.Join(root, "Applications/Xcode.app/Contents/version.plist"))
	if err != nil || len(version) > 65536 || !bytes.Contains(version, []byte("27C47")) {
		return args
	}
	if _, err := os.Stat(filepath.Join(toolchain, "usr/metal/32023/bin/metal")); err != nil {
		return args
	}
	return append([]string{"-toolchain", id}, args...)
}

func (w *worker) authorized(r *http.Request) bool {
	header := r.Header.Get("Authorization")
	if !strings.HasPrefix(header, "Bearer ") {
		return false
	}
	value := strings.TrimPrefix(header, "Bearer ")
	return subtle.ConstantTimeCompare([]byte(value), []byte(w.token)) == 1
}

func (w *worker) serveHTTP(out http.ResponseWriter, r *http.Request) {
	if !w.authorized(r) {
		http.Error(out, "unauthorized", http.StatusUnauthorized)
		return
	}
	if r.URL.Path == "/v1/status" && r.Method == http.MethodGet {
		out.Header().Set("Content-Type", "application/json")
		_ = json.NewEncoder(out).Encode(map[string]any{"protocol": 1, "bootstrap_available": w.bootstrap})
		return
	}
	if r.URL.Path != "/v1/run" || r.Method != http.MethodPost {
		http.NotFound(out, r)
		return
	}
	if !w.bootstrap {
		http.Error(out, "guest bootstrap unavailable", http.StatusServiceUnavailable)
		return
	}
	r.Body = http.MaxBytesReader(out, r.Body, 65536)
	var req struct {
		Args []string `json:"args"`
	}
	dec := json.NewDecoder(r.Body)
	dec.DisallowUnknownFields()
	if err := dec.Decode(&req); err != nil || len(req.Args) == 0 || len(req.Args) > 128 {
		http.Error(out, "invalid arguments", http.StatusBadRequest)
		return
	}
	if err := dec.Decode(new(any)); err != io.EOF {
		http.Error(out, "invalid request", http.StatusBadRequest)
		return
	}
	for _, a := range req.Args {
		if len(a) > 8192 || strings.ContainsRune(a, 0) {
			http.Error(out, "invalid argument", http.StatusBadRequest)
			return
		}
	}
	select {
	case w.slot <- struct{}{}:
		defer func() { <-w.slot }()
	default:
		http.Error(out, "worker busy", http.StatusConflict)
		return
	}
	ctx, cancel := context.WithTimeout(r.Context(), 30*time.Minute)
	defer cancel()
	// A shell trampoline keeps process creation independent of Xcode's
	// bootstrap work on the emulated guest. Arguments are passed verbatim.
	args := matchingMetalArgs(req.Args, "/")
	command := append([]string{"-c", `exec "$@"`, "macdroid-xcode", w.executable}, args...)
	cmd := exec.CommandContext(ctx, "/bin/sh", command...)
	cmd.Dir = w.directory
	// Give each build its own session and terminate its process group on
	// cancellation. Xcode can spawn helpers that inherit output descriptors.
	cmd.SysProcAttr = &syscall.SysProcAttr{Setsid: true}
	cmd.Cancel = func() error {
		if cmd.Process == nil {
			return os.ErrProcessDone
		}
		return syscall.Kill(-cmd.Process.Pid, syscall.SIGKILL)
	}
	// File-backed output avoids inherited pipe descriptors and pipe backpressure
	// when Xcode launches helpers in the emulated macOS session.
	cmd.Env = append(os.Environ(), "NSUnbufferedIO=YES")
	logFile, err := os.CreateTemp("", "macdroid-xcode-*.log")
	if err != nil {
		http.Error(out, "cannot create build log", 500)
		return
	}
	defer os.Remove(logFile.Name())
	defer logFile.Close()
	cmd.Stdout = logFile
	cmd.Stderr = logFile
	done := make(chan error, 1)
	go func() {
		done <- cmd.Run()
	}()
	out.Header().Set("Content-Type", "application/x-ndjson")
	out.Header().Set("Cache-Control", "no-store")
	enc := json.NewEncoder(out)
	controller := http.NewResponseController(out)
	ticker := time.NewTicker(200 * time.Millisecond)
	defer ticker.Stop()
	heartbeat := time.NewTicker(5 * time.Second)
	defer heartbeat.Stop()
	var offset int64
	send := func(e event) error {
		_ = controller.SetWriteDeadline(time.Now().Add(15 * time.Second))
		if err := enc.Encode(e); err != nil {
			return err
		}
		err := controller.Flush()
		if err == http.ErrNotSupported {
			return nil
		}
		return err
	}
	drain := func() error {
		buf := make([]byte, 24*1024)
		for {
			n, err := logFile.ReadAt(buf, offset)
			if n > 0 {
				offset += int64(n)
				if e := send(event{Data: base64.StdEncoding.EncodeToString(buf[:n])}); e != nil {
					return e
				}
			}
			if err == io.EOF {
				return nil
			}
			if err != nil {
				return err
			}
			if ctx.Err() != nil {
				return ctx.Err()
			}
		}
	}
	// Send headers before waiting for the child to start or produce output.
	if err := send(event{Heartbeat: true}); err != nil {
		cancel()
		<-done
		return
	}
	var result error
stream:
	for {
		select {
		case result = <-done:
			_ = drain()
			break stream
		case <-ticker.C:
			if err := drain(); err != nil {
				cancel()
				<-done
				return
			}
		case <-heartbeat.C:
			if err := send(event{Heartbeat: true}); err != nil {
				cancel()
				<-done
				return
			}
		case <-ctx.Done():
			cancel()
			<-done
			return
		}
	}
	code := 0
	if result != nil {
		if e, ok := result.(*exec.ExitError); ok {
			code = e.ExitCode()
		} else {
			code = 127
		}
		if code < 0 {
			code = 134
		}
	}
	_ = send(event{Exit: &code})
}

func main() {
	tokenPath := flag.String("token-file", "/Users/darwin/MacDroid/guest-worker/token", "private token file")
	address := flag.String("listen", "127.0.0.1:0", "loopback listener")
	directory := flag.String("workspace", "/Users/darwin/MacDroid", "existing guest workspace")
	flag.Parse()
	host, _, err := net.SplitHostPort(*address)
	if err != nil || net.ParseIP(host) == nil || !net.ParseIP(host).IsLoopback() {
		log.Fatal("listen address must be a loopback IP")
	}
	if info, err := os.Stat(*directory); err != nil || !info.IsDir() {
		log.Fatal("workspace must exist")
	}
	listener, err := net.Listen("tcp", *address)
	if err != nil {
		log.Fatal(err)
	}
	defer listener.Close()
	if err = os.MkdirAll(filepath.Dir(*tokenPath), 0700); err != nil {
		log.Fatal(err)
	}
	secret := make([]byte, 32)
	if _, err = rand.Read(secret); err != nil {
		log.Fatal(err)
	}
	token := base64.RawURLEncoding.EncodeToString(secret)
	f, err := os.OpenFile(*tokenPath, os.O_WRONLY|os.O_CREATE|os.O_EXCL, 0600)
	if err != nil {
		log.Fatal("token file already exists or cannot be created")
	}
	defer os.Remove(*tokenPath)
	if _, err = fmt.Fprint(f, token); err != nil {
		f.Close()
		log.Fatal("cannot write token")
	}
	if err = f.Close(); err != nil {
		log.Fatal("cannot close token")
	}
	// Publish the dynamically assigned loopback port beside the private token.
	endpoint := filepath.Join(filepath.Dir(*tokenPath), "endpoint")
	port := listener.Addr().(*net.TCPAddr).Port
	if err = os.WriteFile(endpoint, []byte(fmt.Sprint(port)), 0600); err != nil {
		log.Fatal("cannot write worker endpoint")
	}
	defer os.Remove(endpoint)
	probeCtx, probeCancel := context.WithTimeout(context.Background(), 5*time.Second)
	bootstrap := exec.CommandContext(probeCtx, "/bin/launchctl", "print", "system").Run() == nil
	probeCancel()
	w := &worker{token: token, executable: "/Applications/Xcode.app/Contents/Developer/usr/bin/xcodebuild", directory: *directory, slot: make(chan struct{}, 1), bootstrap: bootstrap}
	server := &http.Server{Handler: http.HandlerFunc(w.serveHTTP), ReadHeaderTimeout: 5 * time.Second, MaxHeaderBytes: 8192}
	ctx, stop := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer stop()
	go func() { <-ctx.Done(); _ = server.Close() }()
	log.Print("MacDroid guest worker listening on loopback; stop with Ctrl-C")
	if err = server.Serve(listener); err != nil && err != http.ErrServerClosed {
		log.Print(err)
	}
}
