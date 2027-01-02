package main

import (
	"context"
	"net"
	"os"
	"time"
	_ "unsafe"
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
