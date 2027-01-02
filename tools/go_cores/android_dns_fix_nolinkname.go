package main

import (
	"context"
	"net"
	"os"
	"time"
)

func init() {
	_, resolvErr := os.Stat("/etc/resolv.conf")
	_, androidPropErr := os.Stat("/system/build.prop")
	if resolvErr != nil || androidPropErr == nil {
		net.DefaultResolver = &net.Resolver{
			PreferGo: true,
			Dial: func(ctx context.Context, network, address string) (net.Conn, error) {
				netType := network
				if netType == "" {
					netType = "udp"
				}
				d := net.Dialer{Timeout: 5 * time.Second}
				if conn, err := d.DialContext(ctx, netType, "1.1.1.1:53"); err == nil {
					return conn, nil
				}
				if conn, err := d.DialContext(ctx, netType, "8.8.8.8:53"); err == nil {
					return conn, nil
				}
				return d.DialContext(ctx, "tcp", "1.1.1.1:53")
			},
		}
	}
}
