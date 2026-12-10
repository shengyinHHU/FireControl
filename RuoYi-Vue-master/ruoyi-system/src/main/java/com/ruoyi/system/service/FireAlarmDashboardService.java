package com.ruoyi.system.service;

import java.util.*;
import org.springframework.stereotype.Service;
import com.github.pagehelper.PageHelper;
import com.ruoyi.system.domain.FireAccessQuery;
import com.ruoyi.system.fire.FireAlarmMaintenance;

/** Bind an alarm snapshot to its maintenance revision; discard a read that crossed a transition. */
@Service
public class FireAlarmDashboardService {
    private final FireAlarmQueryService alarms;
    private final FireAlarmMaintenance maintenance;
    public FireAlarmDashboardService(FireAlarmQueryService alarms,FireAlarmMaintenance maintenance) { this.alarms=alarms;this.maintenance=maintenance; }
    private Map<String,Object> unavailable(FireAlarmMaintenance.State state) { return Map.of("control",state,"available",false,"rows",List.of()); }
    public Map<String,Object> snapshot() {
        var before=maintenance.read();
        if(before.paused()) return unavailable(before);
        List<Map<String,Object>> rows;
        try {
            var query=new FireAccessQuery();query.setWorkflowStatus("open");
            PageHelper.startPage(1,1000);
            rows=alarms.alarms(query);
        } catch(RuntimeException error) {
            var after=maintenance.read();
            if(!after.revision().equals(before.revision())) return unavailable(after);
            throw error;
        } finally { PageHelper.clearPage(); }
        var after=maintenance.read();
        if(!after.revision().equals(before.revision())) return unavailable(after);
        return Map.of("control",after,"available",true,"rows",rows);
    }
}
