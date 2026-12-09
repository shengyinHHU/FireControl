package com.ruoyi.system.fire.sms;

import java.util.Map;
import java.util.List;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Arrays;
import tools.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.ruoyi.common.exception.ServiceException;

/** Global operator-managed recipients. Provider credentials remain external configuration. */
@Service
public class FireAlarmSmsSettings {
    static final String RULE = "dachang-fire-v1";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int MAX_RECIPIENTS = 100;
    private final JdbcTemplate db;
    public FireAlarmSmsSettings(JdbcTemplate db) { this.db=db; }
    public record Update(List<String> mobiles, Long revision) { }
    public Map<String,Object> read() {
        var row=db.queryForMap("SELECT recipients,revision,DATE_FORMAT(updated_at,'%Y-%m-%d %H:%i:%s') updatedAt FROM fire_alarm_sms_settings WHERE rule_id=?",RULE);
        row.put("mobiles",recipients(row.remove("recipients").toString()));
        return row;
    }
    static List<String> recipients(String json) { return Arrays.asList(JSON.readValue(json,String[].class)); }
    @Transactional(rollbackFor=Exception.class)
    public Map<String,Object> save(Update input, String operator) {
        if(input==null || input.revision()==null || input.revision()<1) throw new ServiceException("请先加载当前短信配置");
        if(input.mobiles()==null) throw new ServiceException("请提供短信接收号码列表");
        if(input.mobiles().size()>MAX_RECIPIENTS) throw new ServiceException("最多配置100个接收号码");
        var mobiles=new ArrayList<String>();
        var unique=new HashSet<String>();
        for(String value:input.mobiles()) {
            String number=mobile(value);
            if(!unique.add(number)) throw new ServiceException("接收号码不能重复");
            mobiles.add(number);
        }
        // Legacy columns remain for repeat-safe upgrades, but recipients is the only sending source.
        int updated=db.update("UPDATE fire_alarm_sms_settings SET recipients=?,mobile1=?,mobile2=?,revision=revision+1,updated_by=?,updated_at=NOW(6) WHERE rule_id=? AND revision=?",
                JSON.writeValueAsString(mobiles),mobiles.isEmpty()?"":mobiles.get(0),mobiles.size()<2?"":mobiles.get(1),operator,RULE,input.revision());
        if(updated!=1) throw new ServiceException("配置已被其他人修改，请重新加载后再保存");
        return read();
    }
    private static String mobile(String value) {
        String number=value==null?"":value.trim();
        if(!number.matches("1[3-9]\\d{9}")) throw new ServiceException("请填写有效的11位手机号码");
        return number;
    }
}
