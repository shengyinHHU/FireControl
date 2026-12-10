package com.ruoyi.system.mapper;

import java.util.List;
import com.ruoyi.system.domain.FirePlace;

public interface FirePlaceMapper
{
    List<FirePlace> selectMapPlaces(FirePlace query);
    FirePlace lockPlace(FirePlace query);
    List<java.util.Map<String, Object>> selectContacts(FirePlace query);
    List<java.util.Map<String, Object>> selectExportPlaces(FirePlace query);
    List<java.util.Map<String, Object>> selectExportContacts(FirePlace query);
}
