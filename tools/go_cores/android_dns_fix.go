package main

import (
	"context"
	"net"
	"os"
	"time"
)

func init() {
	if _, err := os.Stat("/etc/resolv.conf"); err != nil {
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
