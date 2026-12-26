// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (c) 2026 Tarek Wasfy
package main

import (
	"bufio"
	"bytes"
	"encoding/base64"
	"encoding/json"
	"io"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"testing"
)

func TestWorkerStreamsFileBackedOutput(t *testing.T) {
	dir := t.TempDir()
	exe := filepath.Join(dir, "xcodebuild")
	if err := os.WriteFile(exe, []byte("#!/bin/sh\ndd if=/dev/zero bs=1024 count=256 2>/dev/null\nsleep 1\n"), 0700); err != nil {
		t.Fatal(err)
	}
	w := &worker{token: "test-token", executable: exe, directory: dir, slot: make(chan struct{}, 1), bootstrap: true}
	server := httptest.NewServer(http.HandlerFunc(w.serveHTTP))
	defer server.Close()
	req, err := http.NewRequest("POST", server.URL+"/v1/run", strings.NewReader(`{"args":["build"]}`))
	if err != nil {
		t.Fatal(err)
	}
	req.Header.Set("Authorization", "Bearer test-token")
	resp, err := http.DefaultClient.Do(req)
	if err != nil {
		t.Fatal(err)
	}
	defer resp.Body.Close()
	reader := bufio.NewReader(resp.Body)
	first, err := reader.ReadBytes('\n')
	if err != nil || !bytes.Contains(first, []byte(`"heartbeat":true`)) {
		t.Fatalf("initial heartbeat: %q, %v", first, err)
	}
	dec := json.NewDecoder(reader)
	total, exit := 0, -1
	for {
		var e event
		if err := dec.Decode(&e); err == io.EOF {
			break
		} else if err != nil {
			t.Fatal(err)
		}
		if e.Data != "" {
			b, err := base64.StdEncoding.DecodeString(e.Data)
			if err != nil {
				t.Fatal(err)
			}
			total += len(b)
		}
		if e.Exit != nil {
			exit = *e.Exit
		}
	}
	if total != 256*1024 || exit != 0 {
		t.Fatalf("output size %d, exit %d", total, exit)
	}
}

func TestMatchingMetalArgs(t *testing.T) {
	root := t.TempDir()
	tc := filepath.Join(root, "Users/darwin/Library/Developer/Toolchains/Metal.xctoolchain")
	for path, content := range map[string]string{
		filepath.Join(tc, "ToolchainInfo.plist"):                             "com.apple.dt.toolchain.Metal.32023.925.10",
		filepath.Join(tc, "usr/metal/32023/bin/metal"):                       "compiler",
		filepath.Join(root, "Applications/Xcode.app/Contents/version.plist"): "27C47",
	} {
		if err := os.MkdirAll(filepath.Dir(path), 0700); err != nil {
			t.Fatal(err)
		}
		if err := os.WriteFile(path, []byte(content), 0700); err != nil {
			t.Fatal(err)
		}
	}
	got := matchingMetalArgs([]string{"-scheme", "Demo", "build"}, root)
	if len(got) != 5 || got[0] != "-toolchain" {
		t.Fatalf("matching build: %v", got)
	}
	explicit := []string{"-toolchain", "custom", "build"}
	if got := matchingMetalArgs(explicit, root); len(got) != 3 || got[1] != "custom" {
		t.Fatalf("explicit toolchain changed: %v", got)
	}
	if got := matchingMetalArgs([]string{"-version"}, root); len(got) != 1 {
		t.Fatalf("non-build changed: %v", got)
	}
}

func TestWorker(t *testing.T) {
	dir := t.TempDir()
	exe := filepath.Join(dir, "xcodebuild")
	if err := os.WriteFile(exe, []byte("#!/bin/sh\nprintf 'Xcode 27.3\\n'\nexit 0\n"), 0700); err != nil {
		t.Fatal(err)
	}
	w := &worker{token: "test-token", executable: exe, directory: dir, slot: make(chan struct{}, 1), bootstrap: true}
	request := func(method, path, body, token string) *httptest.ResponseRecorder {
		r := httptest.NewRequest(method, path, strings.NewReader(body))
		if token != "" {
			r.Header.Set("Authorization", "Bearer "+token)
		}
		out := httptest.NewRecorder()
		w.serveHTTP(out, r)
		return out
	}
	if request("GET", "/v1/status", "", "").Code != http.StatusUnauthorized {
		t.Fatal("missing authentication accepted")
	}
	if request("POST", "/v1/run", `{"args":[]}`, "test-token").Code != 400 {
		t.Fatal("empty arguments accepted")
	}
	if request("POST", "/v1/run", `{"args":["-version"]} {}`, "test-token").Code != 400 {
		t.Fatal("trailing JSON accepted")
	}
	out := request("POST", "/v1/run", `{"args":["-version"]}`, "test-token")
	if out.Code != 200 {
		t.Fatal(out.Code)
	}
	var data bytes.Buffer
	exit := -1
	decoder := json.NewDecoder(out.Body)
	for decoder.More() {
		var e event
		if err := decoder.Decode(&e); err != nil {
			t.Fatal(err)
		}
		if e.Data != "" {
			b, err := base64.StdEncoding.DecodeString(e.Data)
			if err != nil {
				t.Fatal(err)
			}
			data.Write(b)
		}
		if e.Exit != nil {
			exit = *e.Exit
		}
	}
	if data.String() != "Xcode 27.3\n" || exit != 0 {
		t.Fatalf("output %q exit %d", data.String(), exit)
	}
	w.slot <- struct{}{}
	if request("POST", "/v1/run", `{"args":["-version"]}`, "test-token").Code != 409 {
		t.Fatal("concurrent job accepted")
	}
	<-w.slot
}
