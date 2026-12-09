package com.ruoyi.web.controller.fire;

import org.springframework.web.bind.annotation.*;
import org.springframework.security.access.prepost.PreAuthorize;
import com.ruoyi.common.annotation.Log;
import com.ruoyi.common.enums.BusinessType;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.system.fire.sms.FireAlarmSmsSettings;

@RestController
@RequestMapping("/fire/alarms/sms-config")
public class FireAlarmSmsController extends BaseController {
    private final FireAlarmSmsSettings settings;
    public FireAlarmSmsController(FireAlarmSmsSettings settings) { this.settings=settings; }
    @GetMapping
    @PreAuthorize("@ss.hasPermi('fire:alarms:list') and @ss.hasPermi('fire:alarms:sms')")
    public AjaxResult read() { return success(settings.read()); }
    @PutMapping
    @PreAuthorize("@ss.hasPermi('fire:alarms:list') and @ss.hasPermi('fire:alarms:sms')")
    @Log(title="火情短信接收号码配置",businessType=BusinessType.UPDATE)
    public AjaxResult save(@RequestBody FireAlarmSmsSettings.Update input) {
        return success(settings.save(input,SecurityUtils.getUsername()));
    }
}
