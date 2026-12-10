package com.ruoyi.system.fire;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import com.ruoyi.common.exception.ServiceException;
import tools.jackson.databind.ObjectMapper;

/** Shared by every backend instance and independent of the MySQL database being restored. No auto-expiry. */
@Service
public class FireAlarmMaintenance {
    public static final String KEY="fire:alarm:maintenance:v1";
    private static final ObjectMapper JSON=new ObjectMapper();
    private static final DefaultRedisScript<Long> CAS=new DefaultRedisScript<>("if redis.call('GET',KEYS[1]) ~= ARGV[1] then return 0 end redis.call('SET',KEYS[1],ARGV[2]); return 1",Long.class);
    private final StringRedisTemplate redis;
    private final FireAlarmUpdates updates;
    public FireAlarmMaintenance(StringRedisTemplate redis,FireAlarmUpdates updates) { this.redis=redis;this.updates=updates; }
    public record State(String revision,boolean paused,String changedAt,String operator) { }
    public record Update(Boolean paused,String revision) { }
    private record Stored(State state,String raw) { }
    private Stored stored() {
        String raw=redis.opsForValue().get(KEY);
        if(raw==null) {
            var initial=new State(UUID.randomUUID().toString(),false,Instant.now().toString(),"system");
            redis.opsForValue().setIfAbsent(KEY,JSON.writeValueAsString(initial));
            raw=redis.opsForValue().get(KEY);
        }
        var state=JSON.readValue(raw,State.class);
        if(state.revision()==null || !state.revision().matches("[0-9a-f-]{36}") || state.changedAt()==null) throw new IllegalStateException("Invalid maintenance state");
        return new Stored(state,raw);
    }
    public State read() {
        try { return stored().state(); }
        catch(RuntimeException error) { throw new ServiceException("报警提示状态暂时不可用，请稍后重试"); }
    }
    public State save(Update input,String operator) {
        if(input==null || input.paused()==null || input.revision()==null) throw new ServiceException("请先加载当前维护状态");
        try {
            var old=stored();
            if(!old.state().revision().equals(input.revision())) throw new ServiceException("维护状态已被其他人修改，请重新加载");
            var next=new State(UUID.randomUUID().toString(),input.paused(),Instant.now().toString(),operator);
            Long changed=redis.execute(CAS,List.of(KEY),old.raw(),JSON.writeValueAsString(next));
            if(!Long.valueOf(1).equals(changed)) throw new ServiceException("维护状态已被其他人修改，请重新加载");
            updates.alarmChangedForAll();
            return next;
        } catch(ServiceException error) { throw error; }
        catch(RuntimeException error) { throw new ServiceException("维护状态保存失败，请重新加载后核对"); }
    }
}
