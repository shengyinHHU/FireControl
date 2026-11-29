package main

import (
	"bytes"
	"context"
	"encoding/binary"
	"encoding/json"
	"fmt"
	"io"
	"net"
	"os"
	"strings"
	"sync"
	"testing"
	"time"
)

// A disposable Go SOCKS endpoint for the Java SDK bridge test. It only dials loopback echo.
func TestDynamicGatewayJavaFixture(t *testing.T) {
	path := os.Getenv("FIRE_DAHUA_GATEWAY_FIXTURE_FILE")
	if path == "" {
		t.Skip("Java fixture not requested")
	}
	echo, err := net.Listen("tcp4", "127.0.0.1:0")
	if err != nil {
		t.Fatal(err)
	}
	defer echo.Close()
	go func() {
		for {
			conn, err := echo.Accept()
			if err != nil {
				return
			}
			go func() { defer conn.Close(); io.Copy(conn, conn) }()
		}
	}()
	listener, err := net.Listen("tcp4", "127.0.0.1:0")
	if err != nil {
		t.Fatal(err)
	}
	gateway := &cameraGateway{}
	if err := gateway.validate(22000); err != nil {
		t.Fatal(err)
	}
	ctx, cancel := context.WithCancel(context.Background())
	defer cancel()
	done := make(chan struct{})
	go func() {
		defer close(done)
		serveCameraProxy(ctx, listener, gateway, func(ctx context.Context, network, address string) (net.Conn, error) {
			if strings.HasPrefix(address, "10.255.255.254:") {
				return nil, fmt.Errorf("fixture offline camera")
			}
			return (&net.Dialer{}).DialContext(ctx, "tcp4", echo.Addr().String())
		})
	}()
	data, _ := json.Marshal(map[string]int{"port": listener.Addr().(*net.TCPAddr).Port})
	if err := os.WriteFile(path, data, 0600); err != nil {
		t.Fatal(err)
	}
	until := time.Now().Add(45 * time.Second)
	for time.Now().Before(until) {
		if _, err := os.Stat(path + ".stop"); err == nil {
			break
		}
		time.Sleep(20 * time.Millisecond)
	}
	cancel()
	select {
	case <-done:
	case <-time.After(3 * time.Second):
		t.Fatal("fixture failed to stop")
	}
}

func TestDynamicGatewayPolicyAndSingleReversePort(t *testing.T) {
	gateway := &cameraGateway{}
	if err := gateway.validate(22000); err != nil {
		t.Fatal(err)
	}
	for _, address := range []string{"10.5.90.150", "10.5.90.158", "10.99.1.200", "172.18.2.1", "192.168.50.1"} {
		if !gateway.permits(address, 37777) {
			t.Fatal(address)
		}
	}
	for _, address := range []string{"127.0.0.1", "169.254.169.254", "8.8.8.8", "camera.invalid", "10.5.090.1", "::1"} {
		if gateway.permits(address, 37777) {
			t.Fatal("unsafe address", address)
		}
	}
	if gateway.permits("10.5.90.150", 22) {
		t.Fatal("unapproved service")
	}
	for _, cidr := range []string{"0.0.0.0/0", "10.0.0.0/7", "127.0.0.0/8", "172.0.0.0/8"} {
		bad := &cameraGateway{AllowedCIDRs: []string{cidr}}
		if bad.validate(22000) == nil {
			t.Fatal("unsafe range", cidr)
		}
	}
	cfg := config{Intercom: intercomConfig{Gateway: gateway}}
	args := strings.Join(cfg.intercomArguments(), " ")
	if strings.Count(args, "-R ") != 1 || !strings.Contains(args, "127.0.0.1:33880:127.0.0.1:33880") || strings.Contains(args, "10.5.90.") {
		t.Fatal(args)
	}
}

func testSOCKS(t *testing.T, address, ip string, port int) (net.Conn, byte) {
	t.Helper()
	conn, err := net.DialTimeout("tcp4", address, time.Second)
	if err != nil {
		t.Fatal(err)
	}
	conn.SetDeadline(time.Now().Add(10 * time.Second))
	if err = writeAll(conn, []byte{5, 1, 0}); err != nil {
		t.Fatal(err)
	}
	var method [2]byte
	if _, err = io.ReadFull(conn, method[:]); err != nil || method != [2]byte{5, 0} {
		t.Fatal(err, method)
	}
	request := []byte{5, 1, 0, 1}
	request = append(request, net.ParseIP(ip).To4()...)
	request = binary.BigEndian.AppendUint16(request, uint16(port))
	if err = writeAll(conn, request); err != nil {
		t.Fatal(err)
	}
	var response [10]byte
	if _, err = io.ReadFull(conn, response[:]); err != nil {
		t.Fatal(err)
	}
	return conn, response[1]
}

func TestDynamicGatewayManyCamerasBinaryIsolationAndShutdown(t *testing.T) {
	gateway := &cameraGateway{MaxConnections: 128}
	if err := gateway.validate(22000); err != nil {
		t.Fatal(err)
	}
	listener, err := net.Listen("tcp4", "127.0.0.1:0")
	if err != nil {
		t.Fatal(err)
	}
	ctx, cancel := context.WithCancel(context.Background())
	defer cancel()
	var targets sync.Map
	dial := func(ctx context.Context, network, address string) (net.Conn, error) {
		targets.Store(address, true)
		a, b := net.Pipe()
		go func() { defer b.Close(); io.Copy(b, b) }()
		return a, nil
	}
	done := make(chan struct{})
	go func() { defer close(done); serveCameraProxy(ctx, listener, gateway, dial) }()
	var workers sync.WaitGroup
	for i := 1; i <= 64; i++ {
		workers.Add(1)
		go func(i int) {
			defer workers.Done()
			conn, code := testSOCKS(t, listener.Addr().String(), fmt.Sprintf("10.5.90.%d", i), 37777)
			defer conn.Close()
			if code != 0 {
				t.Errorf("connect rejected %d", code)
				return
			}
			data := bytes.Repeat([]byte{byte(i), 0, 255, 1}, 16384)
			sent := make(chan error, 1)
			go func() { sent <- writeAll(conn, data) }()
			received := make([]byte, len(data))
			if _, err := io.ReadFull(conn, received); err != nil || !bytes.Equal(received, data) {
				t.Errorf("stream crossed cameras: %d %v", i, err)
			}
			if err := <-sent; err != nil {
				t.Error(err)
			}
		}(i)
	}
	workers.Wait()
	count := 0
	targets.Range(func(key, value any) bool { count++; return true })
	if count != 64 {
		t.Fatal("camera list was truncated", count)
	}
	rejected, code := testSOCKS(t, listener.Addr().String(), "169.254.169.254", 37777)
	rejected.Close()
	if code != 2 {
		t.Fatal("metadata not denied", code)
	}
	active, code := testSOCKS(t, listener.Addr().String(), "10.5.90.200", 37777)
	defer active.Close()
	if code != 0 {
		t.Fatal(code)
	}
	cancel()
	select {
	case <-done:
	case <-time.After(3 * time.Second):
		t.Fatal("gateway shutdown leaked active streams")
	}
	active.SetReadDeadline(time.Now().Add(time.Second))
	var one [1]byte
	if _, err := active.Read(one[:]); err == nil {
		t.Fatal("active stream survived stop")
	}
}
