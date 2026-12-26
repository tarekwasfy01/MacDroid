// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (c) 2026 Tarek Wasfy
package main

import (
	"bytes"
	"encoding/base64"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"testing"
)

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
