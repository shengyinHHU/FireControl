package com.ruoyi.web.controller.fire;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.access.prepost.PreAuthorize;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.system.service.FireAlarmPlaceService;
@RestController
@RequestMapping("/fire/alarms/{id}/place-link")
public class FireAlarmPlaceController extends BaseController {
 private final FireAlarmPlaceService service;
 public FireAlarmPlaceController(FireAlarmPlaceService s){service=s;}
 @GetMapping
 @PreAuthorize("@ss.hasPermi('fire:alarms:list') and @ss.hasPermi('fire:places:list')")
 public AjaxResult candidates(@PathVariable String id,@RequestParam(defaultValue="") String keyword){return success(service.candidates(id,keyword));}
 public record Link(Long placeId){}
 @PutMapping
 @PreAuthorize("@ss.hasPermi('fire:alarms:edit') and @ss.hasPermi('fire:places:list')")
 public AjaxResult link(@PathVariable String id,@RequestBody Link body){if(body.placeId()==null||body.placeId()<=0)return error("请选择有效场所");service.link(id,body.placeId());return success();}
}
