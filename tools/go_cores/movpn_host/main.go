package main

import (
	"bufio"
	"bytes"
	"context"
	"crypto/sha1"
	"crypto/subtle"
	"encoding/base64"
	"encoding/binary"
	"encoding/hex"
	"errors"
	"flag"
	"fmt"
	"io"
	"net"
	"net/http"
	"os"
	"strings"
	"sync"
	"time"
	_ "unsafe"
)

const wsMagicGUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"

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

type dnsCacheEntry struct {
	ips     []net.IP
	expires time.Time
}

var (
	dnsCacheMu sync.RWMutex
	dnsCache   = make(map[string]dnsCacheEntry, 256)
)

func lookupHostCached(ctx context.Context, host string) ([]net.IP, error) {
	key := strings.ToLower(strings.TrimSpace(host))
	now := time.Now()
	dnsCacheMu.RLock()
	if ent, ok := dnsCache[key]; ok && now.Before(ent.expires) && len(ent.ips) > 0 {
		dnsCacheMu.RUnlock()
		return ent.ips, nil
	}
	dnsCacheMu.RUnlock()

	addrs, err := net.DefaultResolver.LookupIPAddr(ctx, key)
	if err != nil || len(addrs) == 0 {
		return nil, fmt.Errorf("dns lookup failed for %s", key)
	}
	ips := make([]net.IP, 0, len(addrs))
	for _, a := range addrs {
		ips = append(ips, a.IP)
	}

	dnsCacheMu.Lock()
	if len(dnsCache) > 2048 {
		dnsCache = make(map[string]dnsCacheEntry, 256)
	}
	dnsCache[key] = dnsCacheEntry{ips: ips, expires: now.Add(120 * time.Second)}
	dnsCacheMu.Unlock()
	return ips, nil
}

func parseUUID(s string) ([16]byte, error) {
	var out [16]byte
	clean := strings.ReplaceAll(strings.TrimSpace(s), "-", "")
	if len(clean) != 32 {
		return out, errors.New("invalid UUID length")
	}
	b, err := hex.DecodeString(clean)
	if err != nil || len(b) != 16 {
		return out, errors.New("invalid UUID hex")
	}
	copy(out[:], b)
	return out, nil
}

func isPrivateOrBlockedIP(ip net.IP) bool {
	if ip == nil {
		return true
	}
	if ip.IsLoopback() || ip.IsPrivate() || ip.IsLinkLocalUnicast() ||
		ip.IsLinkLocalMulticast() || ip.IsMulticast() || ip.IsUnspecified() {
		return true
	}
	// Block CGNAT 100.64.0.0/10
	if ip4 := ip.To4(); ip4 != nil {
		if ip4[0] == 100 && ip4[1] >= 64 && ip4[1] <= 127 {
			return true
		}
	}
	return false
}

func dialPublic(ctx context.Context, network, host string, port uint16) (net.Conn, error) {
	var targetIPs []net.IP
	if parsed := net.ParseIP(host); parsed != nil {
		targetIPs = []net.IP{parsed}
	} else {
		ips, err := lookupHostCached(ctx, host)
		if err != nil {
			return nil, err
		}
		targetIPs = ips
	}
	// Strict LAN isolation: reject if ANY resolved IP is private/local
	for _, ip := range targetIPs {
		if isPrivateOrBlockedIP(ip) {
			return nil, errors.New("blocked private LAN destination")
		}
	}
	dialer := &net.Dialer{Timeout: 10 * time.Second, KeepAlive: 30 * time.Second}
	// Prefer IPv4 first for maximum mobile stability & speed
	var ordered []net.IP
	for _, ip := range targetIPs {
		if ip.To4() != nil {
			ordered = append(ordered, ip)
		}
	}
	for _, ip := range targetIPs {
		if ip.To4() == nil {
			ordered = append(ordered, ip)
		}
	}
	var lastErr error
	for _, ip := range ordered {
		addr := net.JoinHostPort(ip.String(), fmt.Sprintf("%d", port))
		c, err := dialer.DialContext(ctx, network, addr)
		if err == nil {
			if tc, ok := c.(*net.TCPConn); ok {
				_ = tc.SetNoDelay(true)
			}
			return c, nil
		}
		lastErr = err
	}
	if lastErr == nil {
		lastErr = errors.New("dial failed")
	}
	return nil, lastErr
}

// High-speed, zero-dependency RFC-6455 WebSocket wrapper over net.Conn
type wsConn struct {
	conn net.Conn
	br   *bufio.Reader
	wmu  sync.Mutex
	rBuf []byte
}

func decodeEarlyData(protoHeader string) []byte {
	s := strings.TrimSpace(protoHeader)
	if s == "" {
		return nil
	}
	for _, enc := range []*base64.Encoding{base64.RawURLEncoding, base64.URLEncoding, base64.RawStdEncoding, base64.StdEncoding} {
		if b, err := enc.DecodeString(s); err == nil && len(b) >= 22 && b[0] == 0 {
			return b
		}
	}
	return nil
}

func upgradeWebSocket(w http.ResponseWriter, r *http.Request) (*wsConn, error) {
	if !strings.EqualFold(r.Header.Get("Upgrade"), "websocket") {
		http.Error(w, "OK", http.StatusOK)
		return nil, errors.New("not websocket")
	}
	key := strings.TrimSpace(r.Header.Get("Sec-WebSocket-Key"))
	if key == "" {
		http.Error(w, "Bad Request", http.StatusBadRequest)
		return nil, errors.New("missing Sec-WebSocket-Key")
	}
	earlyData := decodeEarlyData(r.Header.Get("Sec-WebSocket-Protocol"))

	hj, ok := w.(http.Hijacker)
	if !ok {
		http.Error(w, "Hijack unsupported", http.StatusInternalServerError)
		return nil, errors.New("hijack unsupported")
	}
	conn, rw, err := hj.Hijack()
	if err != nil {
		return nil, err
	}
	if tc, ok := conn.(*net.TCPConn); ok {
		_ = tc.SetNoDelay(true)
	}
	sum := sha1.Sum([]byte(key + wsMagicGUID))
	accept := base64.StdEncoding.EncodeToString(sum[:])
	resp := "HTTP/1.1 101 Switching Protocols\r\n" +
		"Upgrade: websocket\r\n" +
		"Connection: Upgrade\r\n" +
		"Sec-WebSocket-Accept: " + accept + "\r\n\r\n"
	if _, err := conn.Write([]byte(resp)); err != nil {
		conn.Close()
		return nil, err
	}
	return &wsConn{conn: conn, br: rw.Reader, rBuf: earlyData}, nil
}

func (ws *wsConn) readFrame() (byte, []byte, error) {
	var hdr [2]byte
	if _, err := io.ReadFull(ws.br, hdr[:]); err != nil {
		return 0, nil, err
	}
	opcode := hdr[0] & 0x0F
	masked := (hdr[1] & 0x80) != 0
	length := uint64(hdr[1] & 0x7F)
	switch length {
	case 126:
		var ext [2]byte
		if _, err := io.ReadFull(ws.br, ext[:]); err != nil {
			return 0, nil, err
		}
		length = uint64(binary.BigEndian.Uint16(ext[:]))
	case 127:
		var ext [8]byte
		if _, err := io.ReadFull(ws.br, ext[:]); err != nil {
			return 0, nil, err
		}
		length = binary.BigEndian.Uint64(ext[:])
	}
	if length > 16*1024*1024 {
		return 0, nil, errors.New("frame too large")
	}
	var maskKey [4]byte
	if masked {
		if _, err := io.ReadFull(ws.br, maskKey[:]); err != nil {
			return 0, nil, err
		}
	}
	payload := make([]byte, length)
	if length > 0 {
		if _, err := io.ReadFull(ws.br, payload); err != nil {
			return 0, nil, err
		}
		if masked {
			for i := range payload {
				payload[i] ^= maskKey[i%4]
			}
		}
	}
	return opcode, payload, nil
}

func (ws *wsConn) writeFrameParts(opcode byte, parts ...[]byte) error {
	ws.wmu.Lock()
	defer ws.wmu.Unlock()
	total := 0
	for _, p := range parts {
		total += len(p)
	}
	var header [10]byte
	header[0] = 0x80 | (opcode & 0x0F)
	var hlen int
	switch {
	case total < 126:
		header[1] = byte(total)
		hlen = 2
	case total <= 65535:
		header[1] = 126
		binary.BigEndian.PutUint16(header[2:4], uint16(total))
		hlen = 4
	default:
		header[1] = 127
		binary.BigEndian.PutUint64(header[2:10], uint64(total))
		hlen = 10
	}
	bufs := make(net.Buffers, 0, 1+len(parts))
	bufs = append(bufs, header[:hlen])
	for _, p := range parts {
		if len(p) > 0 {
			bufs = append(bufs, p)
		}
	}
	_, err := bufs.WriteTo(ws.conn)
	return err
}

func (ws *wsConn) writeFrame(opcode byte, payload []byte) error {
	return ws.writeFrameParts(opcode, payload)
}

func (ws *wsConn) Read(p []byte) (int, error) {
	for len(ws.rBuf) == 0 {
		op, payload, err := ws.readFrame()
		if err != nil {
			return 0, err
		}
		switch op {
		case 0x0, 0x1, 0x2:
			if len(payload) > 0 {
				ws.rBuf = payload
			}
		case 0x8:
			_ = ws.writeFrame(0x8, nil)
			return 0, io.EOF
		case 0x9:
			_ = ws.writeFrame(0xA, payload)
		case 0xA:
		}
	}
	n := copy(p, ws.rBuf)
	ws.rBuf = ws.rBuf[n:]
	return n, nil
}

func (ws *wsConn) Write(p []byte) (int, error) {
	if len(p) == 0 {
		return 0, nil
	}
	if err := ws.writeFrame(0x2, p); err != nil {
		return 0, err
	}
	return len(p), nil
}

func (ws *wsConn) Close() error {
	return ws.conn.Close()
}

func handleVless(ws *wsConn, expectedUUID [16]byte) {
	defer ws.Close()
	reader := bufio.NewReaderSize(ws, 64*1024)

	var head [18]byte
	if _, err := io.ReadFull(reader, head[:]); err != nil {
		return
	}
	if head[0] != 0 {
		return
	}
	if subtle.ConstantTimeCompare(head[1:17], expectedUUID[:]) != 1 {
		return
	}
	addonLen := int(head[17])
	if addonLen > 0 {
		if _, err := io.CopyN(io.Discard, reader, int64(addonLen)); err != nil {
			return
		}
	}

	var cmdPortAtyp [4]byte
	if _, err := io.ReadFull(reader, cmdPortAtyp[:]); err != nil {
		return
	}
	cmd := cmdPortAtyp[0]
	port := binary.BigEndian.Uint16(cmdPortAtyp[1:3])
	atyp := cmdPortAtyp[3]

	var host string
	switch atyp {
	case 1:
		var b [4]byte
		if _, err := io.ReadFull(reader, b[:]); err != nil {
			return
		}
		host = net.IP(b[:]).String()
	case 2:
		l, err := reader.ReadByte()
		if err != nil {
			return
		}
		db := make([]byte, int(l))
		if _, err := io.ReadFull(reader, db); err != nil {
			return
		}
		host = string(db)
	case 3:
		var b [16]byte
		if _, err := io.ReadFull(reader, b[:]); err != nil {
			return
		}
		host = net.IP(b[:]).String()
	default:
		return
	}

	ctx, cancel := context.WithTimeout(context.Background(), 12*time.Second)
	defer cancel()

	switch cmd {
	case 1: // TCP
		remote, err := dialPublic(ctx, "tcp", host, port)
		if err != nil {
			return
		}
		defer remote.Close()

		var wg sync.WaitGroup
		wg.Add(2)
		go func() {
			defer wg.Done()
			buf := make([]byte, 64*1024)
			_, _ = io.CopyBuffer(remote, reader, buf)
			if tc, ok := remote.(*net.TCPConn); ok {
				_ = tc.CloseWrite()
			}
			_ = remote.SetReadDeadline(time.Now().Add(5 * time.Second))
		}()
		go func() {
			defer wg.Done()
			buf := make([]byte, 64*1024)
			first := true
			vlessRespHdr := []byte{0x00, 0x00}
			for {
				n, rerr := remote.Read(buf)
				if n > 0 {
					var werr error
					if first {
						first = false
						werr = ws.writeFrameParts(0x2, vlessRespHdr, buf[:n])
					} else {
						werr = ws.writeFrame(0x2, buf[:n])
					}
					if werr != nil {
						break
					}
				}
				if rerr != nil {
					if first {
						_ = ws.writeFrame(0x2, vlessRespHdr)
					}
					break
				}
			}
			_ = ws.Close()
		}()
		wg.Wait()

	case 2: // UDP
		remote, err := dialPublic(ctx, "udp", host, port)
		if err != nil {
			return
		}
		defer remote.Close()

		var respOnce sync.Once
		sendWithHeader := func(pkt []byte) error {
			var frame bytes.Buffer
			respOnce.Do(func() {
				frame.Write([]byte{0x00, 0x00})
			})
			var lb [2]byte
			binary.BigEndian.PutUint16(lb[:], uint16(len(pkt)))
			frame.Write(lb[:])
			frame.Write(pkt)
			_, err := ws.Write(frame.Bytes())
			return err
		}

		var wg sync.WaitGroup
		wg.Add(2)
		go func() {
			defer wg.Done()
			var lb [2]byte
			for {
				if _, err := io.ReadFull(reader, lb[:]); err != nil {
					_ = remote.Close()
					return
				}
				n := int(binary.BigEndian.Uint16(lb[:]))
				if n == 0 {
					continue
				}
				pkt := make([]byte, n)
				if _, err := io.ReadFull(reader, pkt); err != nil {
					_ = remote.Close()
					return
				}
				_ = remote.SetWriteDeadline(time.Now().Add(15 * time.Second))
				if _, err := remote.Write(pkt); err != nil {
					return
				}
			}
		}()
		go func() {
			defer wg.Done()
			buf := make([]byte, 65535)
			for {
				_ = remote.SetReadDeadline(time.Now().Add(20 * time.Second))
				n, err := remote.Read(buf)
				if err != nil {
					_ = ws.Close()
					return
				}
				if err := sendWithHeader(buf[:n]); err != nil {
					return
				}
			}
		}()
		wg.Wait()
	}
}

func main() {
	listenAddr := flag.String("listen", "127.0.0.1:18443", "local listen address")
	uuidStr := flag.String("uuid", "", "VLESS UUID")
	wsPath := flag.String("path", "/movpn", "WebSocket path")
	flag.Parse()

	uuid, err := parseUUID(*uuidStr)
	if err != nil {
		fmt.Fprintf(os.Stderr, "FATAL: %v\n", err)
		os.Exit(2)
	}

	ln, err := net.Listen("tcp", *listenAddr)
	if err != nil {
		fmt.Fprintf(os.Stderr, "FATAL: listen %s: %v\n", *listenAddr, err)
		os.Exit(3)
	}

	mux := http.NewServeMux()
	mux.HandleFunc(*wsPath, func(w http.ResponseWriter, r *http.Request) {
		ws, err := upgradeWebSocket(w, r)
		if err != nil {
			return
		}
		handleVless(ws, uuid)
	})
	mux.HandleFunc("/", func(w http.ResponseWriter, r *http.Request) {
		w.WriteHeader(http.StatusOK)
		_, _ = w.Write([]byte("OK"))
	})

	fmt.Printf("MOVPN_HOST_READY %s\n", *listenAddr)
	_ = os.Stdout.Sync()

	srv := &http.Server{
		Handler:           mux,
		ReadHeaderTimeout: 10 * time.Second,
	}
	if err := srv.Serve(ln); err != nil {
		fmt.Fprintf(os.Stderr, "FATAL: serve: %v\n", err)
		os.Exit(4)
	}
}
