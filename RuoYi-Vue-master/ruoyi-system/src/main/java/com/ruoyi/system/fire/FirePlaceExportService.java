package com.ruoyi.system.fire;

import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import com.ruoyi.common.annotation.DataScope;
import com.ruoyi.system.domain.FirePlace;
import com.ruoyi.system.mapper.FirePlaceMapper;

/** One consistent snapshot, with exactly the same row visibility as the place list. */
@Service
public class FirePlaceExportService {
    private final FirePlaceMapper mapper;
    public FirePlaceExportService(FirePlaceMapper mapper) { this.mapper=mapper; }
    public record Snapshot(List<Map<String,Object>> places, Map<String,List<Map<String,Object>>> contacts) { }

    @Transactional(readOnly=true, isolation=Isolation.REPEATABLE_READ)
    @DataScope(deptAlias="p",userAlias="p",userField="supervisor_user_id",permission="fire:places:list")
    public Snapshot snapshot(FirePlace query) {
        var places=mapper.selectExportPlaces(query);
        var contacts=new LinkedHashMap<String,List<Map<String,Object>>>();
        for(var row:mapper.selectExportContacts(query))
            contacts.computeIfAbsent(row.get("place_id").toString(),key->new ArrayList<>()).add(row);
        return new Snapshot(places,contacts);
    }
}
