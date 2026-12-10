package com.ruoyi.web.controller.fire;

import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.security.access.prepost.PreAuthorize;
import com.ruoyi.common.annotation.Log;
import com.ruoyi.common.enums.BusinessType;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.system.fire.FirePlaceImportService;
import com.ruoyi.system.fire.FirePlaceExcel;

@RestController
@RequestMapping("/fire/places/import")
public class FirePlaceImportController extends BaseController {
 private final FirePlaceImportService service;
 public FirePlaceImportController(FirePlaceImportService s){service=s;}
 @PreAuthorize("@ss.hasPermi('fire:places:import') and @ss.hasPermi('fire:places:list')")
 @PostMapping("/preview")
 public AjaxResult preview(@RequestParam("file")MultipartFile file)throws Exception {
  if(file.isEmpty()||file.getSize()>10*1024*1024)throw new ServiceException("请选择不超过10MB的标准.xlsx文件");
  return success(service.preview(file.getBytes(),file.getOriginalFilename(),SecurityUtils.getUserId(),SecurityUtils.isAdmin(SecurityUtils.getUserId())));
 }
 @PreAuthorize("@ss.hasPermi('fire:places:import') and @ss.hasPermi('fire:places:list')")
 @PostMapping("/template")
 public void template(jakarta.servlet.http.HttpServletResponse response)throws Exception {
  response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
  response.setHeader("Content-Disposition","attachment; filename=place-import-template.xlsx");
  FirePlaceExcel.template(response.getOutputStream());
 }
 public record Confirm(String batchId){}
 @PreAuthorize("@ss.hasPermi('fire:places:import') and @ss.hasPermi('fire:places:list')")
 @Log(title="重点场所导入",businessType=BusinessType.IMPORT,isSaveResponseData=false)
 @PostMapping("/confirm")
 public AjaxResult confirm(@RequestBody Confirm data){return success(service.commit(data.batchId(),SecurityUtils.getUserId(),SecurityUtils.getDeptId(),SecurityUtils.getUsername(),SecurityUtils.isAdmin(SecurityUtils.getUserId())));}
}
