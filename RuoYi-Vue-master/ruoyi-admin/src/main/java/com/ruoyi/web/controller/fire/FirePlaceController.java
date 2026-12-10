package com.ruoyi.web.controller.fire;

import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import com.ruoyi.common.annotation.Log;
import com.ruoyi.common.enums.BusinessType;
import com.ruoyi.system.service.FirePlaceWriteService;
import com.ruoyi.system.fire.FirePlaceExportService;
import com.ruoyi.system.fire.FirePlaceExcel;
import com.ruoyi.common.core.page.TableDataInfo;
import org.springframework.web.bind.annotation.RestController;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.system.domain.FirePlace;
import com.ruoyi.system.service.IFirePlaceService;

/** 消防场所地图接口，沿用若依登录、权限及数据范围控制。 */
@RestController
@RequestMapping("/fire/places")
public class FirePlaceController extends BaseController
{
    @Autowired
    private IFirePlaceService placeService;
    @Autowired
    private FirePlaceWriteService writes;
    @Autowired
    private FirePlaceExportService exports;

    @PreAuthorize("@ss.hasPermi('fire:places:list') and @ss.hasPermi('fire:places:export')")
    @Log(title="重点场所导出",businessType=BusinessType.EXPORT,isSaveResponseData=false)
    @PostMapping("/export")
    public void export(jakarta.servlet.http.HttpServletResponse response)throws java.io.IOException {
        // No request-bound filters or page parameters: export every currently visible place.
        var snapshot=exports.snapshot(new FirePlace());
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setHeader("Content-Disposition","attachment; filename=key-places.xlsx; filename*=UTF-8''%E9%87%8D%E7%82%B9%E5%9C%BA%E6%89%80.xlsx");
        response.setHeader("Cache-Control","no-store");
        FirePlaceExcel.write(snapshot,response.getOutputStream());
    }

    @PreAuthorize("@ss.hasPermi('fire:places:list') and @ss.hasPermi('fire:places:edit')")
    @GetMapping("/{placeId}/edit")
    public AjaxResult editor(@PathVariable Long placeId) {
        FirePlace query=new FirePlace();query.setPlaceId(placeId);return success(writes.editor(query));
    }

    @PreAuthorize("@ss.hasPermi('fire:places:list') and @ss.hasPermi('fire:places:add')")
    @PostMapping
    @Log(title="重点场所",businessType=BusinessType.INSERT)
    public AjaxResult add(@RequestBody FirePlace body) { return success(writes.create(body)); }

    @PreAuthorize("@ss.hasPermi('fire:places:list') and @ss.hasPermi('fire:places:edit')")
    @PutMapping("/{placeId}")
    @Log(title="重点场所",businessType=BusinessType.UPDATE)
    public AjaxResult edit(@PathVariable Long placeId,@RequestBody FirePlace body) {
        body.setPlaceId(placeId);writes.update(body);return success();
    }

    @PreAuthorize("@ss.hasPermi('fire:places:list') and @ss.hasPermi('fire:places:remove')")
    @DeleteMapping("/{placeId}")
    @Log(title="重点场所",businessType=BusinessType.DELETE)
    public AjaxResult remove(@PathVariable Long placeId,@RequestParam Long revision) {
        FirePlace query=new FirePlace();query.setPlaceId(placeId);query.setRevision(revision);writes.delete(query);return success();
    }

    @PreAuthorize("@ss.hasPermi('fire:places:list')")
    @GetMapping("/map")
    public AjaxResult map(FirePlace query)
    {
        query.setMapOnly(true);
        List<FirePlace> rows = placeService.selectMapPlaces(query);
        // One extra record detects truncation without silently claiming complete coverage.
        boolean truncated = rows.size() > 5000;
        return success(truncated ? rows.subList(0, 5000) : rows).put("truncated", truncated);
    }

    @PreAuthorize("@ss.hasPermi('fire:places:list')")
    @GetMapping("/list")
    public TableDataInfo list(FirePlace query)
    {
        query.setMapOnly(false);
        startPage();
        return getDataTable(placeService.selectMapPlaces(query));
    }

    @PreAuthorize("@ss.hasPermi('fire:places:list')")
    @GetMapping("/{placeId}")
    public AjaxResult getInfo(@PathVariable Long placeId)
    {
        FirePlace query = new FirePlace();
        query.setPlaceId(placeId);
        query.setMapOnly(false);
        List<FirePlace> rows = placeService.selectMapPlaces(query);
        return rows.isEmpty() ? error("场所不存在或无权访问") : success(rows.get(0));
    }
    @PreAuthorize("@ss.hasPermi('fire:places:list')")
    @GetMapping("/{placeId}/contacts")
    public AjaxResult contacts(@PathVariable Long placeId)
    {
        FirePlace query = new FirePlace();
        query.setPlaceId(placeId);
        return success(placeService.selectContacts(query));
    }
}
