package main

import (
	"context"
	"encoding/base64"
	"encoding/hex"
	"encoding/json"
	"flag"
	"fmt"
	"io"
	"log"
	"net"
	"net/netip"
	"os"
	"os/signal"
	"strings"
	"sync"
	"syscall"
	"time"

	"golang.zx2c4.com/wireguard/conn"
	"golang.zx2c4.com/wireguard/device"
	"golang.zx2c4.com/wireguard/tun/netstack"
)

type TunnelConfig struct {
	Name          string `json:"name"`
	Listen        string `json:"listen"`
	Target        string `json:"target"`
	LocalIP       string `json:"local_ip"`
	PrivateKey    string `json:"private_key"`
	PeerPublicKey string `json:"peer_public_key"`
	Endpoint      string `json:"endpoint"`
	MTU           int    `json:"mtu"`
	KeepaliveSec  int    `json:"keepalive_sec"`
}

type ProxyConfig struct {
	Tunnels []TunnelConfig `json:"tunnels"`
}

func b64ToHex(b64 string) (string, error) {
	raw, err := base64.StdEncoding.DecodeString(strings.TrimSpace(b64))
	if err != nil {
		return "", err
	}
	if len(raw) != 32 {
		return "", fmt.Errorf("invalid wireguard key length %d", len(raw))
	}
	return hex.EncodeToString(raw), nil
}

func resolveEndpoint(ep string) (string, error) {
	host, port, err := net.SplitHostPort(strings.TrimSpace(ep))
	if err != nil {
		return "", err
	}
	if ip := net.ParseIP(host); ip != nil {
		return net.JoinHostPort(ip.String(), port), nil
	}
	ips, err := net.LookupIP(host)
	if err != nil || len(ips) == 0 {
		return "", fmt.Errorf("lookup %s: %v", host, err)
	}
	for _, ip := range ips {
		if v4 := ip.To4(); v4 != nil {
			return net.JoinHostPort(v4.String(), port), nil
		}
	}
	return net.JoinHostPort(ips[0].String(), port), nil
}

func startTunnel(ctx context.Context, cfg TunnelConfig) error {
	if cfg.PrivateKey == "" || cfg.PeerPublicKey == "" || cfg.Endpoint == "" || cfg.LocalIP == "" {
		return fmt.Errorf("tunnel %q missing required fields", cfg.Name)
	}
	privHex, err := b64ToHex(cfg.PrivateKey)
	if err != nil {
		return fmt.Errorf("tunnel %q private_key: %w", cfg.Name, err)
	}
	pubHex, err := b64ToHex(cfg.PeerPublicKey)
	if err != nil {
		return fmt.Errorf("tunnel %q peer_public_key: %w", cfg.Name, err)
	}
	epResolved, err := resolveEndpoint(cfg.Endpoint)
	if err != nil {
		return fmt.Errorf("tunnel %q endpoint %q: %w", cfg.Name, cfg.Endpoint, err)
	}
	localAddr, err := netip.ParseAddr(strings.TrimSpace(strings.Split(cfg.LocalIP, "/")[0]))
	if err != nil {
		return fmt.Errorf("tunnel %q local_ip %q: %w", cfg.Name, cfg.LocalIP, err)
	}
	mtu := cfg.MTU
	if mtu <= 0 {
		mtu = 1280
	}
	keepalive := cfg.KeepaliveSec
	if keepalive <= 0 {
		keepalive = 25
	}

	tun, tnet, err := netstack.CreateNetTUN([]netip.Addr{localAddr}, nil, mtu)
	if err != nil {
		return fmt.Errorf("tunnel %q netstack tun: %w", cfg.Name, err)
	}
	logger := device.NewLogger(device.LogLevelError, fmt.Sprintf("[wg:%s] ", cfg.Name))
	dev := device.NewDevice(tun, conn.NewDefaultBind(), logger)

	ipc := fmt.Sprintf(
		"private_key=%s\npublic_key=%s\nendpoint=%s\nallowed_ip=0.0.0.0/0\npersistent_keepalive_interval=%d\n",
		privHex, pubHex, epResolved, keepalive,
	)
	if err := dev.IpcSet(ipc); err != nil {
		dev.Close()
		return fmt.Errorf("tunnel %q ipc set: %w", cfg.Name, err)
	}
	if err := dev.Up(); err != nil {
		dev.Close()
		return fmt.Errorf("tunnel %q up: %w", cfg.Name, err)
	}

	ln, err := net.Listen("tcp", cfg.Listen)
	if err != nil {
		dev.Close()
		return fmt.Errorf("tunnel %q listen %s: %w", cfg.Name, cfg.Listen, err)
	}
	log.Printf("[wg:%s] ready %s -> %s via %s (local=%s)", cfg.Name, cfg.Listen, cfg.Target, epResolved, localAddr)

	go func() {
		<-ctx.Done()
		_ = ln.Close()
		dev.Close()
	}()

	go func() {
		for {
			c, err := ln.Accept()
			if err != nil {
				return
			}
			go func(src net.Conn) {
				defer src.Close()
				dialCtx, cancel := context.WithTimeout(ctx, 8*time.Second)
				dst, err := tnet.DialContext(dialCtx, "tcp", cfg.Target)
				cancel()
				if err != nil {
					return
				}
				defer dst.Close()
				var wg sync.WaitGroup
				wg.Add(2)
				go func() { defer wg.Done(); _, _ = io.Copy(dst, src) }()
				go func() { defer wg.Done(); _, _ = io.Copy(src, dst) }()
				wg.Wait()
			}(c)
		}
	}()
	return nil
}

func main() {
	cfgPath := flag.String("config", "", "path to wgproxy JSON config")
	flag.Parse()
	if *cfgPath == "" {
		log.Fatal("--config is required")
	}
	raw, err := os.ReadFile(*cfgPath)
	if err != nil {
		log.Fatalf("read config: %v", err)
	}
	var cfg ProxyConfig
	if err := json.Unmarshal(raw, &cfg); err != nil {
		log.Fatalf("parse config: %v", err)
	}

	ctx, stop := signal.NotifyContext(context.Background(), syscall.SIGINT, syscall.SIGTERM)
	defer stop()

	started := 0
	for _, t := range cfg.Tunnels {
		if err := startTunnel(ctx, t); err != nil {
			log.Printf("skip tunnel %q: %v", t.Name, err)
			continue
		}
		started++
	}
	if started == 0 {
		log.Fatal("no valid wireguard tunnels started")
	}

	<-ctx.Done()
	log.Println("wgproxy shutting down")
}
