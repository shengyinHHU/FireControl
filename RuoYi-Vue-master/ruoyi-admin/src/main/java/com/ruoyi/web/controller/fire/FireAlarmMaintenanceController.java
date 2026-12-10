package com.ruoyi.web.controller.fire;

import org.springframework.web.bind.annotation.*;
import org.springframework.security.access.prepost.PreAuthorize;
import com.ruoyi.common.annotation.Log;
import com.ruoyi.common.enums.BusinessType;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.system.fire.FireAlarmMaintenance;
import com.ruoyi.system.service.FireAlarmDashboardService;

@RestController
@RequestMapping("/fire/alarms")
public class FireAlarmMaintenanceController extends BaseController {
    private final FireAlarmMaintenance maintenance;
    private final FireAlarmDashboardService dashboard;
    public FireAlarmMaintenanceController(FireAlarmMaintenance maintenance,FireAlarmDashboardService dashboard) { this.maintenance=maintenance;this.dashboard=dashboard; }
    @ModelAttribute
    public void noCache(jakarta.servlet.http.HttpServletResponse response) { response.setHeader("Cache-Control","no-store"); }
    @GetMapping("/maintenance") @PreAuthorize("@ss.hasPermi('fire:alarms:list')")
    public AjaxResult state() { return success(maintenance.read()); }
    @PutMapping("/maintenance") @PreAuthorize("@ss.hasPermi('fire:alarms:list') and @ss.hasPermi('fire:alarms:maintenance')")
    @Log(title="大屏报警提示维护",businessType=BusinessType.UPDATE)
    public AjaxResult save(@RequestBody FireAlarmMaintenance.Update input) { return success(maintenance.save(input,SecurityUtils.getUsername())); }
    @GetMapping("/dashboard") @PreAuthorize("@ss.hasPermi('fire:alarms:list')")
    public AjaxResult snapshot() { return success(dashboard.snapshot()); }
}
