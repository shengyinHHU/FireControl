package main

import (
	"context"
	"encoding/binary"
	"errors"
	"fmt"
	"io"
	"net"
	"strconv"
	"sync"
	"time"
)

// One loopback SOCKS5 endpoint carried by the existing authenticated SSH transport.
// Only literal private IPv4 addresses within configured VPN ranges may be reached.
type cameraGateway struct {
	LocalPort      int      `json:"local_port"`
	ServerPort     int      `json:"server_port"`
	AllowedCIDRs   []string `json:"allowed_cidrs"`
	AllowedPorts   []int    `json:"allowed_ports"`
	MaxConnections int      `json:"max_connections"`
	networks       []*net.IPNet
}

func (gateway *cameraGateway) validate(receiverPort int) error {
	if gateway.LocalPort == 0 {
		gateway.LocalPort = 33880
	}
	if gateway.ServerPort == 0 {
		gateway.ServerPort = 33880
	}
	if gateway.MaxConnections == 0 {
		gateway.MaxConnections = 128
	}
	if gateway.LocalPort < 1024 || gateway.LocalPort > 65535 || gateway.ServerPort < 1024 || gateway.ServerPort > 65535 || gateway.ServerPort == receiverPort || gateway.MaxConnections < 1 || gateway.MaxConnections > 4096 {
		return errors.New("动态对讲网关端口或并发连接限制无效")
	}
	if len(gateway.AllowedCIDRs) == 0 {
		gateway.AllowedCIDRs = []string{"10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16"}
	}
	if len(gateway.AllowedPorts) == 0 {
		gateway.AllowedPorts = []int{37777}
	}
	gateway.networks = nil
	for _, cidr := range gateway.AllowedCIDRs {
		address, network, err := net.ParseCIDR(cidr)
		if err != nil || address.To4() == nil {
			return errors.New("VPN网关网段必须为专网IPv4 CIDR")
		}
		ones, bits := network.Mask.Size()
		last := append(net.IP(nil), network.IP.To4()...)
		for i := range last {
			last[i] |= ^network.Mask[i]
		}
		if bits != 32 || ones == 0 || !privateIPv4(network.IP.String()) || !privateIPv4(last.String()) {
			return errors.New("VPN网关网段不得包含公网、回环或链路本地地址")
		}
		gateway.networks = append(gateway.networks, network)
	}
	for _, port := range gateway.AllowedPorts {
		if port < 1 || port > 65535 {
			return errors.New("SDK允许端口无效")
		}
	}
	return nil
}

func (gateway *cameraGateway) permits(address string, port int) bool {
	if !privateIPv4(address) {
		return false
	}
	ip := net.ParseIP(address)
	for _, allowed := range gateway.AllowedPorts {
		if allowed != port {
			continue
		}
		for _, network := range gateway.networks {
			if network.Contains(ip) {
				return true
			}
		}
	}
	return false
}

type cameraDial func(context.Context, string, string) (net.Conn, error)

func serveCameraProxy(ctx context.Context, listener net.Listener, gateway *cameraGateway, dial cameraDial) {
	var workers sync.WaitGroup
	connections := make(map[net.Conn]bool)
	var mutex sync.Mutex
	slots := make(chan struct{}, gateway.MaxConnections)
	shutdown := make(chan struct{})
	go func() {
		select {
		case <-ctx.Done():
			listener.Close()
			mutex.Lock()
			for conn := range connections {
				conn.Close()
			}
			mutex.Unlock()
		case <-shutdown:
		}
	}()
	defer close(shutdown)
	defer workers.Wait()
	for {
		conn, err := listener.Accept()
		if err != nil {
			return
		}
		select {
		case slots <- struct{}{}:
		default:
			conn.Close()
			continue
		}
		mutex.Lock()
		if ctx.Err() != nil {
			mutex.Unlock()
			conn.Close()
			<-slots
			return
		}
		connections[conn] = true
		mutex.Unlock()
		workers.Add(1)
		go func() {
			defer workers.Done()
			defer func() { <-slots; mutex.Lock(); delete(connections, conn); mutex.Unlock(); conn.Close() }()
			handleCameraProxy(ctx, conn, gateway, dial)
		}()
	}
}

func handleCameraProxy(ctx context.Context, client net.Conn, gateway *cameraGateway, dial cameraDial) {
	client.SetDeadline(time.Now().Add(10 * time.Second))
	var hello [2]byte
	if _, err := io.ReadFull(client, hello[:]); err != nil || hello[0] != 5 || hello[1] == 0 {
		return
	}
	methods := make([]byte, int(hello[1]))
	if _, err := io.ReadFull(client, methods); err != nil {
		return
	}
	noAuth := false
	for _, method := range methods {
		if method == 0 {
			noAuth = true
		}
	}
	if !noAuth {
		writeAll(client, []byte{5, 255})
		return
	}
	if writeAll(client, []byte{5, 0}) != nil {
		return
	}
	var request [4]byte
	if _, err := io.ReadFull(client, request[:]); err != nil {
		return
	}
	reply := func(code byte) { writeAll(client, []byte{5, code, 0, 1, 0, 0, 0, 0, 0, 0}) }
	if request[0] != 5 || request[1] != 1 || request[2] != 0 {
		reply(7)
		return
	}
	if request[3] != 1 {
		reply(8)
		return
	} // No DNS or IPv6 escape from VPN policy.
	var target [6]byte
	if _, err := io.ReadFull(client, target[:]); err != nil {
		return
	}
	address, port := net.IP(target[:4]).String(), int(binary.BigEndian.Uint16(target[4:]))
	if !gateway.permits(address, port) {
		reply(2)
		return
	}
	dialCtx, cancel := context.WithTimeout(ctx, 5*time.Second)
	remote, err := dial(dialCtx, "tcp4", net.JoinHostPort(address, strconv.Itoa(port)))
	cancel()
	if err != nil {
		reply(5)
		return
	}
	defer remote.Close()
	if writeAll(client, []byte{5, 0, 0, 1, 0, 0, 0, 0, 0, 0}) != nil {
		return
	}
	client.SetDeadline(time.Time{})
	done := make(chan struct{})
	go func() {
		select {
		case <-ctx.Done():
			remote.Close()
			client.Close()
		case <-done:
		}
	}()
	defer close(done)
	copied := make(chan struct{})
	go func() {
		io.Copy(remote, client)
		if tcp, ok := remote.(*net.TCPConn); ok {
			tcp.CloseWrite()
		}
		close(copied)
	}()
	io.Copy(client, remote)
	client.Close()
	remote.Close()
	<-copied
}

func (app *relayApp) runCameraGateway(ctx context.Context) {
	gateway := app.cfg.Intercom.Gateway
	listener, err := net.Listen("tcp4", net.JoinHostPort("127.0.0.1", strconv.Itoa(gateway.LocalPort)))
	if err != nil {
		app.logger.Printf("动态对讲网关监听失败，用传转发继续运行：%v", err)
		return
	}
	defer listener.Close()
	proxyCtx, cancel := context.WithCancel(ctx)
	defer cancel()
	done := make(chan struct{})
	go func() {
		defer close(done)
		serveCameraProxy(proxyCtx, listener, gateway, (&net.Dialer{KeepAlive: 30 * time.Second}).DialContext)
	}()
	app.logger.Printf("动态对讲网关：服务器127.0.0.1:%d → 麒麟127.0.0.1:%d → VPN摄像机；无需逐台端口映射", gateway.ServerPort, gateway.LocalPort)
	app.runSSH(ctx, "动态对讲", app.cfg.intercomArguments())
	cancel()
	<-done
}

func probeCameraAddress(ctx context.Context, cfg *config, address string) error {
	if !cfg.Intercom.Enabled || cfg.Intercom.Gateway == nil {
		return errors.New("当前目标未启用动态对讲网关")
	}
	host, portText, err := net.SplitHostPort(address)
	if err != nil {
		return err
	}
	port, err := strconv.Atoi(portText)
	if err != nil || !cfg.Intercom.Gateway.permits(host, port) {
		return fmt.Errorf("地址不在VPN网段/SDK允许端口中：%s", address)
	}
	conn, err := (&net.Dialer{Timeout: time.Duration(cfg.ConnectSeconds * float64(time.Second))}).DialContext(ctx, "tcp4", address)
	if err == nil {
		conn.Close()
	}
	return err
}
