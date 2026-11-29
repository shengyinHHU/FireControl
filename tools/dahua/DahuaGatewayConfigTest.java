import java.util.*;
import org.springframework.boot.context.config.ConfigDataEnvironmentPostProcessor;
import org.springframework.boot.context.properties.bind.*;
import org.springframework.core.env.*;
import com.ruoyi.system.fire.dahua.DahuaProperties;

public class DahuaGatewayConfigTest {
 public static void main(String[] args){
  for(String profiles:List.of("druid","druid,prod")){
   var env=new StandardEnvironment();
   env.getPropertySources().addFirst(new MapPropertySource("test",Map.of("spring.config.location","classpath:/application.yml","spring.profiles.active",profiles,"fire.video.dahua.credentials.default.password","gateway-test-fixture")));
   ConfigDataEnvironmentPostProcessor.applyTo(env);
   var config=Binder.get(env).bind("fire.video.dahua",Bindable.of(DahuaProperties.class)).get();config.validateTunnels();
   if(config.getGateway().isEnabled()!=profiles.contains("prod")||config.getGateway().getPort()!=33880||!config.getTunnels().isEmpty())throw new AssertionError("Incorrect production/dev gateway configuration");
   if(config.credential("default").getPassword().isBlank())throw new AssertionError("Missing packaged credentials");
   System.out.println("GATEWAY_CONFIG_OK profiles="+profiles+" dynamic="+config.getGateway().isEnabled()+" fixedCameraMappings=0");
  }
 }
}
