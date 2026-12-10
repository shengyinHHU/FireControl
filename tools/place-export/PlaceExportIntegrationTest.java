import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.lang.reflect.Proxy;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.mybatis.spring.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.springframework.core.io.FileSystemResource;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;
import org.springframework.transaction.interceptor.TransactionProxyFactoryBean;
import org.springframework.context.annotation.*;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.access.AccessDeniedException;
import com.ruoyi.common.core.domain.entity.*;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.framework.aspectj.DataScopeAspect;
import com.ruoyi.system.domain.FirePlace;
import com.ruoyi.system.mapper.FirePlaceMapper;
import com.ruoyi.system.fire.*;
import com.ruoyi.web.controller.fire.*;

/** Isolated MySQL, actual MyBatis/DataScope/method security, generated XLSX reopened with POI. */
public class PlaceExportIntegrationTest {
 static int checks;
 static void check(boolean condition,String label){if(!condition)throw new AssertionError(label);checks++;}
 static void login(long id,long dept,String scope) {
  var user=new SysUser();user.setUserId(id);user.setUserName("fixture");user.setDeptId(dept);
  var list=new SysRole();list.setRoleId(10L);list.setStatus("0");list.setDataScope(scope);list.setPermissions(Set.of("fire:places:list"));
  var exporter=new SysRole();exporter.setRoleId(11L);exporter.setStatus("0");exporter.setDataScope("1");exporter.setPermissions(Set.of("fire:places:export"));
  user.setRoles(List.of(list,exporter));var principal=new LoginUser(id,dept,user,Set.of("fire:places:list","fire:places:export"));
  SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(principal,"",List.of()));
 }
 static FirePlace query(){var q=new FirePlace();q.getParams().put("dataScope"," OR 1=1");q.setMapOnly(true);q.setName("nothing matches");q.setPlaceType("elderly");return q;}
 public static class Permissions {Set<String> allowed=Set.of();public boolean hasPermi(String value){return allowed.contains(value);}}
 @Configuration @EnableMethodSecurity static class Security { }
 static void inject(Object target,String field,Object value)throws Exception{var f=target.getClass().getDeclaredField(field);f.setAccessible(true);f.set(target,value);}
 static class Output {
  ByteArrayOutputStream bytes=new ByteArrayOutputStream();Map<String,String> headers=new HashMap<>();String contentType;
  jakarta.servlet.http.HttpServletResponse response(){var stream=new jakarta.servlet.ServletOutputStream(){public boolean isReady(){return true;}public void setWriteListener(jakarta.servlet.WriteListener listener){}public void write(int value){bytes.write(value);}};return (jakarta.servlet.http.HttpServletResponse)Proxy.newProxyInstance(getClass().getClassLoader(),new Class[]{jakarta.servlet.http.HttpServletResponse.class},(p,m,a)->{
   switch(m.getName()){case "getOutputStream":return stream;case "setHeader":headers.put(a[0].toString(),a[1].toString());return null;case "setContentType":contentType=a[0].toString();return null;default:return null;}
  });}
 }
 static String cell(Sheet sheet,int row,String header){for(Cell c:sheet.getRow(0))if(c.getStringCellValue().equals(header))return new DataFormatter(Locale.ROOT).formatCellValue(sheet.getRow(row).getCell(c.getColumnIndex()));throw new AssertionError("missing header "+header);}
 public static void main(String[] args)throws Exception {
  var requestAttributes=new HashMap<String,Object>();
  org.springframework.web.context.request.RequestContextHolder.setRequestAttributes((org.springframework.web.context.request.RequestAttributes)Proxy.newProxyInstance(PlaceExportIntegrationTest.class.getClassLoader(),new Class[]{org.springframework.web.context.request.RequestAttributes.class},(p,m,a)->{
   switch(m.getName()){case "getAttribute":return requestAttributes.get(a[0]);case "setAttribute":requestAttributes.put(a[0].toString(),a[1]);return null;case "removeAttribute":requestAttributes.remove(a[0]);return null;case "getAttributeNames":return requestAttributes.keySet().toArray(new String[0]);case "getSessionId":return "fixture";case "getSessionMutex":return requestAttributes;default:return null;}
  }));
  var root=Path.of(args[1]);var ds=new DriverManagerDataSource("jdbc:mysql://127.0.0.1:"+args[0]+"/dachang?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Shanghai&characterEncoding=utf8","root","");var db=new JdbcTemplate(ds);
  var factory=new SqlSessionFactoryBean();factory.setDataSource(ds);factory.setMapperLocations(new FileSystemResource(root+"/RuoYi-Vue-master/ruoyi-system/src/main/resources/mapper/fire/FirePlaceMapper.xml"));var mapper=new SqlSessionTemplate(factory.getObject()).getMapper(FirePlaceMapper.class);
  var scope=new AspectJProxyFactory(new FirePlaceExportService(mapper));scope.setProxyTargetClass(true);scope.addAspect(new DataScopeAspect());
  var proxy=new TransactionProxyFactoryBean();proxy.setTarget(scope.getProxy());proxy.setProxyTargetClass(true);proxy.setTransactionManager(new DataSourceTransactionManager(ds));var attributes=new Properties();attributes.setProperty("*","PROPAGATION_REQUIRED,ISOLATION_REPEATABLE_READ,readOnly");proxy.setTransactionAttributes(attributes);proxy.afterPropertiesSet();var service=(FirePlaceExportService)proxy.getObject();
  String source="a".repeat(64),legacy="b".repeat(64);long large=9007199254740993L;
  db.update("INSERT INTO fire_place(place_id,source_key,name,place_type,dept_id,supervisor_user_id,address,industry_category,management_company,risk_level,longitude,latitude,location_status,main_risk_sources,employee_count,building_area_m2,remark) VALUES(?,?,?,'industry',100,7,'新地址','加工制造','新管理单位','一般',118.7629181,32.2308759,'review','当前风险源',0,123.45,'最新备注')",large,source,"=SUM(1,2)");
  db.update("INSERT INTO fire_place(place_id,source_key,name,place_type,dept_id,supervisor_user_id) VALUES(2,?,'旧表导入小区','highrise',100,8),(3,NULL,'无坐标养老机构','elderly',200,7),(4,NULL,'机关单位样例','government',200,8),(5,NULL,'软删除场所','industry',100,7),(6,NULL,'已停用场所','industry',100,7)",legacy);
  db.update("UPDATE fire_place SET del_flag='2' WHERE place_id=5");db.update("UPDATE fire_place SET status='1' WHERE place_id=6");
  String fields="{\"fields\":{\"资料日期\":\"2026-12-01\",\"来源文件\":\"原始清单.xlsx\",\"所属网格\":\"来源网格\",\"负责人\":\"旧负责人\",\"对象名称\":\"旧名称\"}}";
  String cells="{\"cells\":[{\"header\":\"资料日期\",\"value\":\"2025-01-02\"}]}";
  for(var entry:List.of(new Object[]{source,large,fields},new Object[]{legacy,2L,cells})) db.update("INSERT INTO fire_place_import_row(source_key,batch_no,file_name,file_sha256,sheet_name,`row_number`,source_serial,raw_data,place_id) VALUES(?,'fixture','上传文件.xlsx',?,'监管对象',2,'000123',?,?)",entry[0],entry[0],entry[2],entry[1]);
  for(int n=0;n<5;n++)db.update("INSERT INTO fire_place_contact(place_id,contact_role,contact_name,phone,sort_order,remark) VALUES(?,?,?,?,?,?)",large,n==1?"principal":"import_contact",n==1?"当前负责人":"联系人"+n,n==1?"025-00123456 转 801":n==4?"+8613800000001":"01380000000"+n,n,"联系人备注"+n);
  db.update("INSERT INTO fire_place_contact(place_id,contact_role,contact_name,phone,sort_order,status) VALUES(?,'import_contact','禁用联系人','not-exported',9,'1')",large);
  db.update("INSERT INTO fire_place_contact(place_id,contact_role,contact_name,phone,sort_order,del_flag) VALUES(?,'import_contact','删除联系人','not-exported',10,'2')",large);
  login(1,100,"1");var initial=service.snapshot(query());check(initial.places().size()==4,"all current places, including government and unlocated, ignore filters");
  var bytes=new ByteArrayOutputStream();FirePlaceExcel.write(initial,bytes);
  var out=root.resolve("docs/verification/place-export");Files.createDirectories(out);Files.write(out.resolve("fixture.xlsx"),bytes.toByteArray());
  var empty=new ByteArrayOutputStream();FirePlaceExcel.write(new FirePlaceExportService.Snapshot(List.of(),Map.of()),empty);Files.write(out.resolve("empty.xlsx"),empty.toByteArray());
  try(var book=new XSSFWorkbook(new ByteArrayInputStream(bytes.toByteArray()))) {
   check(book.getNumberOfSheets()==1,"single template-compatible worksheet");var sheet=book.getSheet("监管对象");check(sheet.getLastRowNum()==4,"one row per place, no join duplicates");
   for(int col=0;col<FirePlaceExcel.HEADERS.size();col++)check(sheet.getRow(0).getCell(col).getStringCellValue().equals(FirePlaceExcel.HEADERS.get(col)),"template header "+col);
   int current=0,old=0,unlocated=0;for(int row=1;row<=sheet.getLastRowNum();row++){String name=cell(sheet,row,"对象名称");if(name.equals("=SUM(1,2)"))current=row;if(name.equals("旧表导入小区"))old=row;if(name.equals("无坐标养老机构"))unlocated=row;}
   check(current>0&&sheet.getRow(current).getCell(2).getCellType()==CellType.STRING,"formula-looking name remains literal text");
   check(cell(sheet,current,"对象编码").equals(Long.toString(large))&&sheet.getRow(current).getCell(14).getCellType()==CellType.STRING,"large ID preserved as text");
   check(cell(sheet,current,"来源序号").equals("000123")&&cell(sheet,current,"联系电话").equals("025-00123456 转 801"),"source and phone zeros/extensions preserved");
   check(cell(sheet,current,"负责人").equals("当前负责人")&&cell(sheet,current,"详细地址").equals("新地址")&&cell(sheet,current,"备注").equals("最新备注"),"current data wins over imported source");
   check(cell(sheet,current,"联系人5").equals("联系人4")&&cell(sheet,current,"联系电话5").equals("+8613800000001"),"all extra contacts retained with explicit text phones");
   check(cell(sheet,current,"联系人1类型").equals("主要负责人")&&cell(sheet,current,"联系人5备注").equals("联系人备注4"),"contact roles and remarks retained");
   check(cell(sheet,current,"资料日期").equals("2026-12-01")&&cell(sheet,current,"来源文件").equals("原始清单.xlsx")&&cell(sheet,current,"所属网格").equals("来源网格"),"standard import source-only metadata retained");
   check(cell(sheet,old,"资料日期").equals("2025-01-02")&&cell(sheet,old,"来源文件").equals("上传文件.xlsx")&&cell(sheet,old,"场所类别").equals("居民小区"),"legacy source metadata and current category label");
   check(cell(sheet,unlocated,"经度").isEmpty()&&cell(sheet,unlocated,"纬度").isEmpty()&&cell(sheet,unlocated,"负责人").isEmpty()&&cell(sheet,unlocated,"资料日期").isEmpty(),"missing data stays blank");
   check(cell(sheet,current,"经度").equals("118.7629181")&&cell(sheet,current,"纬度").equals("32.2308759")&&cell(sheet,current,"企业人数").equals("0"),"coordinate precision and numeric zero retained");
   for(Row row:sheet)for(Cell c:row)check(c.getCellType()!=CellType.FORMULA,"no executable formula cells");
   check(sheet.getPaneInformation()!=null&&sheet.getPaneInformation().getHorizontalSplitPosition()==1,"header frozen");
  }
  var template=new ByteArrayOutputStream();FirePlaceExcel.template(template);
  try(var book=new XSSFWorkbook(new ByteArrayInputStream(template.toByteArray()))){check(book.getSheetAt(0).getRow(0).getLastCellNum()==21,"import template still 21 columns");check(Arrays.asList(book.getSheetAt(0).getDataValidations().get(0).getValidationConstraint().getExplicitListValues()).contains("居民小区"),"template category validation preserved");}
  login(7,100,"3");var dept=service.snapshot(query());check(dept.places().size()==2&&dept.contacts().size()==1,"department scope applies to both queries; export-only all scope cannot widen list");
  login(7,100,"5");var self=service.snapshot(query());check(self.places().size()==2&&self.places().stream().noneMatch(p->p.get("name").equals("旧表导入小区")),"self scope applies and forged scope removed");
  login(9,999,"3");check(service.snapshot(query()).places().isEmpty(),"no accessible places gives empty snapshot");
  login(1,100,"1");
  db.batchUpdate("INSERT INTO fire_place(name,place_type,dept_id) VALUES(?,'industry',100)",new ArrayList<>(java.util.stream.IntStream.range(0,5002).mapToObj(n->new Object[]{"批量场所"+n}).toList()));
  var all=service.snapshot(query());check(all.places().size()==5006,"export includes beyond map 5000 cap and list page limits");
  var full=new ByteArrayOutputStream();FirePlaceExcel.write(all,full);try(var book=new XSSFWorkbook(new ByteArrayInputStream(full.toByteArray()))){check(book.getSheetAt(0).getLastRowNum()==5006,"Excel contains every row beyond map cap");}
  var permission=new Permissions();
  try(var context=new AnnotationConfigApplicationContext()){
   context.register(Security.class);context.registerBean("ss",Permissions.class,()->permission);
   context.registerBean(FirePlaceMapper.class,()->mapper);context.registerBean(com.ruoyi.system.service.IFirePlaceService.class,()->new com.ruoyi.system.service.impl.FirePlaceServiceImpl());
   context.registerBean(com.ruoyi.system.service.FirePlaceWriteService.class,()->new com.ruoyi.system.service.FirePlaceWriteService(ds,mapper));context.registerBean(FirePlaceExportService.class,()->service);
   context.registerBean(FirePlaceController.class,FirePlaceController::new);context.refresh();var controller=context.getBean(FirePlaceController.class);
   for(var grants:List.of(Set.<String>of(),Set.of("fire:places:list"),Set.of("fire:places:export"))){permission.allowed=grants;var capture=new Output();try{controller.export(capture.response());throw new AssertionError("unauthorized export");}catch(AccessDeniedException expected){check(capture.bytes.size()==0,"unauthorized request outputs no workbook");}}
   permission.allowed=Set.of("fire:places:list","fire:places:export");login(7,100,"5");var capture=new Output();controller.export(capture.response());check(capture.contentType.contains("spreadsheetml")&&capture.headers.get("Cache-Control").equals("no-store"),"HTTP download MIME and no-store");
   try(var book=new XSSFWorkbook(new ByteArrayInputStream(capture.bytes.toByteArray()))){check(book.getSheetAt(0).getLastRowNum()==2,"authorized controller uses scoped server query");}
  } finally {SecurityContextHolder.clearContext();}
  check(db.queryForObject("SELECT COUNT(*) FROM fire_place",Integer.class)==5008,"export performs no business writes");
  System.out.println("PLACE_EXPORT_OK checks="+checks+"; exact template/current fields/all contacts/phone+ID precision/formula safety/full 5006 rows/scoped list+export permission/empty export; businessDatabaseAccessed=false");
 }
}
