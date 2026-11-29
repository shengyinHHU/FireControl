package com.ruoyi.system.fire.dahua;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;

/** A short-lived loopback endpoint for the native SDK, routed through one Kylin SOCKS tunnel. */
public final class DahuaGateway implements AutoCloseable {
 public static final class Unavailable extends IOException { Unavailable(Throwable cause){super("麒麟动态对讲通道尚未连接，请先完成现场网关升级",cause);} }
 private final DahuaEndpointStore.Endpoint target;
 private final DahuaProperties.Gateway config;
 private final ServerSocket listener;
 private final Set<Socket> sockets=ConcurrentHashMap.newKeySet();
 private final AtomicReference<Socket> initial=new AtomicReference<>();
 private final Semaphore slots=new Semaphore(32);
 private final ExecutorService workers=Executors.newCachedThreadPool(task->{Thread t=new Thread(task,"dahua-vpn-stream");t.setDaemon(true);return t;});
 private volatile boolean closed;
 public DahuaGateway(DahuaEndpointStore.Endpoint target,DahuaProperties.Gateway config)throws IOException {
  if(!DahuaEndpointStore.privateIpv4(target.host())||target.port()<1||target.port()>65535)throw new IllegalArgumentException("摄像机专网地址无效");
  this.target=target;this.config=config;
  Socket first=connect();
  try{listener=new ServerSocket(0,16,InetAddress.getByName("127.0.0.1"));}
  catch(IOException failure){first.close();workers.shutdownNow();throw failure;}
  initial.set(first);
  Thread acceptor=new Thread(this::accept,"dahua-vpn-listener");acceptor.setDaemon(true);acceptor.start();
 }
 public DahuaEndpointStore.Endpoint endpoint(){return new DahuaEndpointStore.Endpoint(target.cameraId(),"127.0.0.1",listener.getLocalPort(),target.credentialRef(),target.enabled(),target.revision());}
 private Socket connect()throws IOException {
  Socket socket=new Socket();
  try {
   try{socket.connect(new InetSocketAddress("127.0.0.1",config.getPort()),config.getConnectTimeoutMillis());}
   catch(IOException failure){throw new Unavailable(failure);}
   socket.setSoTimeout(config.getConnectTimeoutMillis());socket.setKeepAlive(true);socket.setTcpNoDelay(true);
   DataInputStream input=new DataInputStream(socket.getInputStream());OutputStream output=socket.getOutputStream();
   output.write(new byte[]{5,1,0});output.flush();
   if(input.readUnsignedByte()!=5||input.readUnsignedByte()!=0)throw new IOException("麒麟网关协议校验失败");
   byte[] ip=InetAddress.getByName(target.host()).getAddress();
   output.write(new byte[]{5,1,0,1});output.write(ip);output.write(target.port()>>>8);output.write(target.port()&255);output.flush();
   int version=input.readUnsignedByte(),reply=input.readUnsignedByte(),reserved=input.readUnsignedByte(),type=input.readUnsignedByte();
   if(version!=5||reserved!=0)throw new IOException("麒麟网关返回格式无效");
   if(reply!=0)throw new IOException(reply==2?"麒麟拒绝该摄像机的VPN网段或SDK端口":"麒麟无法连接摄像机 "+target.host()+":"+target.port()+"，请检查VPN路由、设备在线状态和SDK端口");
   int length=switch(type){case 1->4;case 4->16;case 3->input.readUnsignedByte();default->throw new IOException("麒麟网关地址格式无效");};
   input.readFully(new byte[length+2]);socket.setSoTimeout(0);
   sockets.add(socket);if(closed){sockets.remove(socket);throw new SocketException("对讲已结束");}return socket;
  }catch(IOException|RuntimeException failure){sockets.remove(socket);try{socket.close();}catch(IOException ignored){}throw failure;}
 }
 private void accept(){
  while(!closed){
   Socket client=null;
   try{
    client=listener.accept();client.setTcpNoDelay(true);client.setKeepAlive(true);
    if(!slots.tryAcquire()){client.close();continue;}
    sockets.add(client);
    if(closed){sockets.remove(client);client.close();slots.release();return;}
    Socket accepted=client;
    try{workers.execute(()->forward(accepted));}
    catch(RejectedExecutionException failure){sockets.remove(client);client.close();slots.release();}
   }catch(IOException failure){if(client!=null)try{client.close();}catch(IOException ignored){}return;}
  }
 }
 private void forward(Socket client){
  Socket remote=null;
  try{
   remote=initial.getAndSet(null);if(remote==null)remote=connect();Socket peer=remote;
   Future<?> uplink=workers.submit(()->copy(client,peer));
   copy(peer,client);
   closeSocket(client);closeSocket(peer);
   try{uplink.get(2,TimeUnit.SECONDS);}catch(Exception ignored){uplink.cancel(true);}
  }catch(IOException|RejectedExecutionException ignored){}
  finally{closeSocket(client);if(remote!=null)closeSocket(remote);slots.release();}
 }
 private static void copy(Socket source,Socket destination){
  try{source.getInputStream().transferTo(destination.getOutputStream());destination.shutdownOutput();}
  catch(IOException failure){try{source.close();}catch(IOException ignored){}try{destination.close();}catch(IOException ignored){}}
 }
 private void closeSocket(Socket socket){sockets.remove(socket);try{socket.close();}catch(IOException ignored){}}
 @Override public void close(){
  closed=true;try{listener.close();}catch(IOException ignored){}
  initial.set(null);for(Socket socket:List.copyOf(sockets))closeSocket(socket);workers.shutdownNow();
 }
}
