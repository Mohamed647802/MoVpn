package main

import (
	"context"
	"flag"
	"fmt"
	"net"
	"os"
	"os/signal"
	"syscall"
	"time"
	_ "unsafe"

	"github.com/xjasonlyu/tun2socks/v2/engine"
)

//go:linkname defaultNS net.defaultNS
var defaultNS []string

func init() {
	_, resolvErr := os.Stat("/etc/resolv.conf")
	_, androidPropErr := os.Stat("/system/build.prop")
	if resolvErr != nil || androidPropErr == nil {
		defaultNS = []string{"1.1.1.1:53", "8.8.8.8:53", "1.0.0.1:53"}
		net.DefaultResolver = &net.Resolver{
			PreferGo: true,
			Dial: func(ctx context.Context, network, address string) (net.Conn, error) {
				d := net.Dialer{Timeout: 5 * time.Second}
				if conn, err := d.DialContext(ctx, "udp", "1.1.1.1:53"); err == nil {
					return conn, nil
				}
				return d.DialContext(ctx, "udp", "8.8.8.8:53")
			},
		}
	}
}

func receiveFd(sockPath string) (int, error) {
	_ = os.Remove(sockPath)
	ln, err := net.ListenUnix("unix", &net.UnixAddr{Name: sockPath, Net: "unix"})
	if err != nil {
		return -1, err
	}
	defer func() {
		_ = ln.Close()
		_ = os.Remove(sockPath)
	}()

	fmt.Println("TUN2SOCKS_WAIT_FD")
	_ = os.Stdout.Sync()

	_ = ln.SetDeadline(time.Now().Add(15 * time.Second))
	conn, err := ln.AcceptUnix()
	if err != nil {
		return -1, err
	}
	defer conn.Close()

	var receivedFd = -1
	var recvErr error
	rawConn, err := conn.SyscallConn()
	if err != nil {
		return -1, err
	}
	err = rawConn.Read(func(fd uintptr) bool {
		buf := make([]byte, 16)
		oob := make([]byte, syscall.CmsgSpace(4))
		_, oobn, _, _, rerr := syscall.Recvmsg(int(fd), buf, oob, 0)
		if rerr == syscall.EAGAIN || rerr == syscall.EWOULDBLOCK {
			return false
		}
		if rerr != nil {
			recvErr = rerr
			return true
		}
		msgs, perr := syscall.ParseSocketControlMessage(oob[:oobn])
		if perr != nil {
			recvErr = perr
			return true
		}
		for _, m := range msgs {
			fds, ferr := syscall.ParseUnixRights(&m)
			if ferr == nil && len(fds) > 0 {
				receivedFd = fds[0]
				return true
			}
		}
		recvErr = fmt.Errorf("no file descriptor in SCM_RIGHTS")
		return true
	})
	if err != nil {
		return -1, err
	}
	if recvErr != nil {
		return -1, recvErr
	}
	if receivedFd < 0 {
		return -1, fmt.Errorf("invalid tun fd")
	}

	// Send 1-byte ACK back to Android service
	_, _ = conn.Write([]byte{1})
	return receivedFd, nil
}

func main() {
	sockPath := flag.String("sock", "", "unix socket path for receiving TUN fd")
	proxyURL := flag.String("proxy", "socks5://127.0.0.1:10808", "upstream socks5 proxy")
	mtu := flag.Int("mtu", 1400, "TUN MTU")
	flag.Parse()

	if *sockPath == "" {
		fmt.Fprintln(os.Stderr, "FATAL: -sock is required")
		os.Exit(2)
	}

	tunFd, err := receiveFd(*sockPath)
	if err != nil {
		fmt.Fprintf(os.Stderr, "FATAL: receive TUN fd: %v\n", err)
		os.Exit(3)
	}

	key := &engine.Key{
		Proxy:    *proxyURL,
		Device:   fmt.Sprintf("fd://%d", tunFd),
		MTU:      *mtu,
		LogLevel: "warn",
	}
	engine.Insert(key)
	engine.Start()
	defer engine.Stop()

	fmt.Printf("TUN2SOCKS_RUNNING fd=%d\n", tunFd)
	_ = os.Stdout.Sync()

	sigCh := make(chan os.Signal, 1)
	signal.Notify(sigCh, syscall.SIGINT, syscall.SIGTERM)
	<-sigCh
}
