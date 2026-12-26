//go:build darwin

package main

import (
	"context"
	"crypto/subtle"
	"flag"
	"fmt"
	"log"
	"net"
	"net/http"
	"os"
	"os/signal"
	"path/filepath"
	"strings"
	"syscall"
	"time"
)

type rootFlag []string

func (r *rootFlag) String() string { return strings.Join(*r, ",") }
func (r *rootFlag) Set(value string) error {
	if strings.TrimSpace(value) == "" {
		return fmt.Errorf("root cannot be empty")
	}
	*r = append(*r, value)
	return nil
}

func main() {
	var roots rootFlag
	var listen, mcpPath, profile, tokenFile string
	var consumeToken bool
	flag.Var(&roots, "root", "explicitly share one folder as name=/absolute/path; repeat to add roots")
	flag.StringVar(&listen, "listen", "127.0.0.1:8765", "loopback MCP listener address")
	flag.StringVar(&mcpPath, "mcp-path", "/mcp", "MCP endpoint path")
	flag.StringVar(&profile, "profile", "readonly", "access profile: full, readonly, or off (control-only)")
	flag.StringVar(&tokenFile, "token-file", "/private/var/tmp/macdroid/mcp/token", "local credential file")
	flag.BoolVar(&consumeToken, "consume-token", true, "remove the credential after reading")
	flag.Parse()
	if flag.NArg() != 0 {
		log.Fatal("unexpected positional arguments")
	}
	if !isLoopbackAddress(listen) {
		log.Fatal("refusing a non-loopback listener; this macOS port is local-only")
	}
	secret, err := os.ReadFile(tokenFile)
	if err != nil {
		log.Fatal("Cannot read local MCP credential")
	}
	if consumeToken {
		_ = os.Remove(tokenFile)
	}
	token := strings.TrimSpace(string(secret))
	if len(token) < 32 {
		log.Fatal("Invalid local MCP credential")
	}
	if !strings.HasPrefix(mcpPath, "/") || strings.Contains(mcpPath, "..") {
		log.Fatal("MCP path must be a clean absolute URL path")
	}
	if profile != "readonly" && profile != "full" && profile != "off" {
		log.Fatal("profile must be full, readonly, or off")
	}
	if len(roots) == 0 && profile != "off" {
		roots = append(roots, "computer=/")
	}

	cfg := DefaultConfig()
	cfg.Listen = listen
	cfg.MCPPath = mcpPath
	fullAccess := profile == "full"
	readAccess := profile != "off"
	cfg.Permissions = Permissions{Read: readAccess, Write: fullAccess, CopyMove: fullAccess, Delete: fullAccess, RunCommands: fullAccess}
	cfg.Roots = make([]RootConfig, 0, len(roots))
	for _, spec := range roots {
		name, path, ok := strings.Cut(spec, "=")
		if !ok || strings.TrimSpace(name) == "" || !filepath.IsAbs(path) {
			log.Fatalf("invalid -root %q; expected name=/absolute/path", spec)
		}
		mode := "readonly"
		if fullAccess {
			mode = "readwrite"
		}
		cfg.Roots = append(cfg.Roots, RootConfig{Name: name, Path: path, Mode: mode})
	}
	if err := cfg.Prepare(); err != nil {
		log.Fatal(err)
	}

	server := NewServer(cfg)
	var httpServer *http.Server
	mux := http.NewServeMux()
	mux.HandleFunc(cfg.MCPPath, server.HandleMCP)
	mux.HandleFunc("/health", server.HandleHealth)
	mux.HandleFunc("/admin/shutdown", func(w http.ResponseWriter, r *http.Request) {
		if r.Method != http.MethodPost {
			http.Error(w, "method not allowed", http.StatusMethodNotAllowed)
			return
		}
		w.WriteHeader(http.StatusAccepted)
		go func() {
			time.Sleep(100 * time.Millisecond)
			ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
			defer cancel()
			_ = httpServer.Shutdown(ctx)
		}()
	})
	mux.HandleFunc("/", func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Path != "/" {
			http.NotFound(w, r)
			return
		}
		w.Header().Set("Content-Type", "text/plain; charset=utf-8")
		_, _ = fmt.Fprintf(w, "Local Workspace MCP v%s\nMCP endpoint: %s\nHealth endpoint: /health\n", version, cfg.MCPPath)
	})
	httpServer = &http.Server{
		Addr: listen,
		Handler: macOSecurityHeaders(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			// A browser on the device must not be able to invoke local tools.
			if r.Header.Get("Origin") != "" ||
				subtle.ConstantTimeCompare([]byte(r.Header.Get("Authorization")), []byte("Bearer "+token)) != 1 {
				http.Error(w, "Unauthorized", http.StatusUnauthorized)
				return
			}
			mux.ServeHTTP(w, r)
		})),
		ReadHeaderTimeout: 10 * time.Second,
		ReadTimeout:       60 * time.Second,
		IdleTimeout:       5 * time.Minute,
	}
	listener, err := net.Listen("tcp", listen)
	if err != nil {
		log.Fatal(err)
	}
	log.Printf("macOS MCP profile=%s listening on %s%s; explicitly shared roots: %d", profile, listen, cfg.MCPPath, len(cfg.Roots))
	stop := make(chan os.Signal, 1)
	signal.Notify(stop, os.Interrupt, syscall.SIGTERM)
	go func() {
		<-stop
		ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
		defer cancel()
		_ = httpServer.Shutdown(ctx)
	}()
	if err := httpServer.Serve(listener); err != nil && err != http.ErrServerClosed {
		log.Fatal(err)
	}
}

func isLoopbackAddress(address string) bool {
	host, _, err := net.SplitHostPort(address)
	if err != nil {
		return false
	}
	if strings.EqualFold(host, "localhost") {
		return true
	}
	ip := net.ParseIP(host)
	return ip != nil && ip.IsLoopback()
}

func macOSecurityHeaders(next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("X-Content-Type-Options", "nosniff")
		w.Header().Set("Cache-Control", "no-store")
		next.ServeHTTP(w, r)
	})
}
