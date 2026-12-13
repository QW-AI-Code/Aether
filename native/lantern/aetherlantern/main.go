// Command aetherlantern runs Lantern's open-source core (radiance) as a plain
// local proxy for Aether, the way Aether already runs psiphon-tunnel-core:
//
//	aetherlantern -listen 127.0.0.1:18890 -data <dir> -logs <dir>
//
// It opens ONE mixed SOCKS5/HTTP listener on loopback (radiance's `novpn`
// build: no TUN device, no system changes, no root), registers an anonymous
// free Lantern user on first start, fetches Lantern's own server config through
// its censorship-resistant fetcher (kindling: domain fronting, AMP, ...) and
// connects the best server automatically. Aether points its tunnel at the
// listener, exactly as it does for Psiphon and Tor.
//
// Status lines on stdout (the only stdout this program writes):
//
//	AETHER-LANTERN STARTING <listen>
//	AETHER-LANTERN RETRY <reason>
//	AETHER-LANTERN READY <listen>
//	AETHER-LANTERN FAILED <reason>
//
// Built by Aether's CI from a pinned radiance commit with -tags novpn; this
// file is copied into radiance's tree as cmd/aetherlantern so radiance's own
// go.mod (with its replace directives) applies. GPL-3.0, like radiance.
package main

import (
	"context"
	"crypto/rand"
	"encoding/hex"
	"flag"
	"fmt"
	"io"
	"net"
	"os"
	"os/signal"
	"path/filepath"
	"strings"
	"sync/atomic"
	"syscall"
	"time"

	"github.com/getlantern/radiance/backend"
)

func say(kind string, detail any) {
	fmt.Fprintf(os.Stdout, "AETHER-LANTERN %s %v\n", kind, detail)
}

// installResolver points Go's own resolver at the given servers. A static
// GOOS=linux binary on Android finds no /etc/resolv.conf and would otherwise
// send every lookup to 127.0.0.1:53, where nothing answers.
func installResolver(raw string) {
	var servers []string
	for _, s := range strings.Split(raw, ",") {
		s = strings.TrimSpace(s)
		if s == "" {
			continue
		}
		if _, _, err := net.SplitHostPort(s); err != nil {
			s = net.JoinHostPort(s, "53")
		}
		servers = append(servers, s)
	}
	if len(servers) == 0 {
		return
	}
	var next atomic.Uint32
	net.DefaultResolver = &net.Resolver{
		PreferGo: true,
		Dial: func(ctx context.Context, network, _ string) (net.Conn, error) {
			d := net.Dialer{Timeout: 4 * time.Second}
			i := int(next.Add(1)) % len(servers)
			return d.DialContext(ctx, network, servers[i])
		},
	}
}

// deviceID returns a random id kept in the data directory. radiance reads
// Options.DeviceID only on GOOS=android/ios (desktop builds derive their own),
// so a GOOS=android build of this launcher must hand it one; on every other
// build it is ignored. Never derived from hardware identifiers.
func deviceID(dataDir string) string {
	path := filepath.Join(dataDir, "aether-device-id")
	if b, err := os.ReadFile(path); err == nil {
		if id := strings.TrimSpace(string(b)); len(id) >= 16 {
			return id
		}
	}
	var buf [16]byte
	if _, err := rand.Read(buf[:]); err != nil {
		return ""
	}
	id := hex.EncodeToString(buf[:])
	_ = os.WriteFile(path, []byte(id), 0o600)
	return id
}

func sleep(ctx context.Context, d time.Duration) bool {
	t := time.NewTimer(d)
	defer t.Stop()
	select {
	case <-ctx.Done():
		return false
	case <-t.C:
		return true
	}
}

func main() {
	listen := flag.String("listen", "127.0.0.1:18890", "loopback address of the mixed SOCKS5/HTTP listener")
	dataDir := flag.String("data", "", "data directory (required)")
	logDir := flag.String("logs", "", "log directory (defaults to <data>/logs)")
	logLevel := flag.String("log-level", "info", "radiance log level")
	locale := flag.String("locale", "fa-IR", "locale reported to Lantern (picks its resolvers for this country)")
	dns := flag.String("dns", "", "comma-separated resolvers for lookups made outside sing-box")
	watchStdin := flag.Bool("watch-stdin", false, "exit when stdin is closed (the parent died)")
	flag.Parse()

	host, _, err := net.SplitHostPort(*listen)
	if err != nil || net.ParseIP(host) == nil || !net.ParseIP(host).IsLoopback() {
		say("FAILED", "-listen must be a loopback ip:port")
		os.Exit(2)
	}
	if *dataDir == "" {
		say("FAILED", "-data is required")
		os.Exit(2)
	}
	if *logDir == "" {
		*logDir = *dataDir + string(os.PathSeparator) + "logs"
	}
	for _, d := range []string{*dataDir, *logDir} {
		if err := os.MkdirAll(d, 0o700); err != nil {
			say("FAILED", err)
			os.Exit(2)
		}
	}
	// Read by radiance's novpn inbound and its logger.
	os.Setenv("RADIANCE_SOCKS_ADDRESS", *listen)
	os.Setenv("RADIANCE_DISABLE_STDOUT_LOG", "true")
	if *dns != "" {
		installResolver(*dns)
	}

	ctx, stop := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer stop()
	if *watchStdin {
		go func() {
			_, _ = io.Copy(io.Discard, os.Stdin)
			stop()
		}()
	}

	say("STARTING", *listen)
	be, err := backend.NewLocalBackend(ctx, backend.Options{
		DataDir:  *dataDir,
		LogDir:   *logDir,
		LogLevel: *logLevel,
		Locale:   *locale,
		DeviceID: deviceID(*dataDir),
		// Aether never shares usage data on the user's behalf: Lantern's
		// telemetry (OpenTelemetry logs/traces) stays off.
		TelemetryConsent:         false,
		PreserveTelemetryConsent: false,
	})
	if err != nil {
		say("FAILED", err)
		os.Exit(1)
	}
	defer be.Close()

	// An anonymous free user, created once and kept in the data directory.
	backoff := 2 * time.Second
	for {
		user, err := be.UserData()
		if err == nil && user != nil {
			break
		}
		if _, err = be.NewUser(ctx); err == nil {
			break
		}
		say("RETRY", fmt.Sprintf("user registration: %v", err))
		if !sleep(ctx, backoff) {
			return
		}
		if backoff < 30*time.Second {
			backoff *= 2
		}
	}

	be.Start()

	// ConnectVPN waits for Lantern's config, then starts the box with the
	// listener above. The context is the program's: the tunnel lives as long
	// as this process does.
	backoff = 2 * time.Second
	for {
		err := be.ConnectVPN(ctx, "")
		if err == nil {
			break
		}
		if ctx.Err() != nil {
			return
		}
		say("RETRY", err)
		if !sleep(ctx, backoff) {
			return
		}
		if backoff < 30*time.Second {
			backoff *= 2
		}
	}
	say("READY", *listen)

	<-ctx.Done()
	_ = be.DisconnectVPN()
}
