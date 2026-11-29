import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import com.ruoyi.system.fire.dahua.*;

/** Go SOCKS fixture + Java native-SDK bridge, without cameras, credentials or audio. */
public class DahuaGatewayTest {
 static DahuaEndpointStore.Endpoint target(int id){return new DahuaEndpointStore.Endpoint(id,"10.5.90."+id,37777,"default",true,1);}
 static void transfer(DahuaGateway route,int value)throws Exception {
  var endpoint=route.endpoint();
  if(!endpoint.host().equals("127.0.0.1"))throw new AssertionError("SDK endpoint exposed externally");
  try(Socket socket=new Socket(endpoint.host(),endpoint.port())){
   socket.setSoTimeout(5000);byte[] payload=new byte[65536];new Random(value).nextBytes(payload);
   var send=CompletableFuture.runAsync(()->{try{socket.getOutputStream().write(payload);}catch(IOException failure){throw new UncheckedIOException(failure);}});
   byte[] response=socket.getInputStream().readNBytes(payload.length);send.get(5,TimeUnit.SECONDS);
   if(!Arrays.equals(payload,response))throw new AssertionError("Binary stream mismatch / cross-camera data");
  }
 }
 public static void main(String[] args)throws Exception {
  var config=new DahuaProperties.Gateway();config.setEnabled(true);config.setPort(Integer.parseInt(args[0]));
  for(int i=1;i<=64;i++)try(var route=new DahuaGateway(target(i),config)){transfer(route,i);transfer(route,i+100);}
  ExecutorService executor=Executors.newFixedThreadPool(16);
  try{
   List<Future<?>> futures=new ArrayList<>();
   for(int i=1;i<=16;i++){int id=i;futures.add(executor.submit(()->{try(var route=new DahuaGateway(target(id),config)){transfer(route,id);}catch(Exception failure){throw new RuntimeException(failure);}}));}
   for(var future:futures)future.get(15,TimeUnit.SECONDS);
  }finally{executor.shutdownNow();}
  try(var route=new DahuaGateway(target(200),config)){
   var e=route.endpoint();try(Socket active=new Socket(e.host(),e.port())){active.setSoTimeout(3000);route.close();if(active.getInputStream().read()!=-1)throw new AssertionError("Close did not terminate stream");}
  }
  for(var endpoint:List.of(new DahuaEndpointStore.Endpoint(1,"127.0.0.1",37777,"default",true,1),new DahuaEndpointStore.Endpoint(1,"8.8.8.8",37777,"default",true,1))){
   try(var ignored=new DahuaGateway(endpoint,config)){throw new AssertionError("Unsafe camera accepted");}catch(IllegalArgumentException expected){}
  }
  try(var ignored=new DahuaGateway(new DahuaEndpointStore.Endpoint(1,"10.5.90.150",22,"default",true,1),config)){throw new AssertionError("Unapproved service accepted");}catch(IOException expected){}
  try(var ignored=new DahuaGateway(new DahuaEndpointStore.Endpoint(1,"10.255.255.254",37777,"default",true,1),config)){throw new AssertionError("Offline camera accepted");}catch(IOException expected){if(expected instanceof DahuaGateway.Unavailable)throw new AssertionError("Camera failure misclassified as gateway failure");}
  int unused;try(ServerSocket temporary=new ServerSocket(0,1,InetAddress.getByName("127.0.0.1"))){unused=temporary.getLocalPort();}
  config.setPort(unused);
  try(var ignored=new DahuaGateway(target(1),config)){throw new AssertionError("Missing gateway accepted");}catch(DahuaGateway.Unavailable expected){}
  System.out.println("GATEWAY_OK cameras=64 concurrentCalls=16 sdkConnectionsPerCamera=2 binaryIsolation=true cleanup=true policy=true");
 }
}
