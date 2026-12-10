package com.ruoyi.system.fire;

import java.io.*;
import java.math.BigDecimal;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.CellRangeAddressList;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import com.ruoyi.common.exception.ServiceException;
import tools.jackson.databind.ObjectMapper;

/** Import and export share the first 21 columns; all received strings stay literal text, never formulas. */
public final class FirePlaceExcel {
    public static final List<String> HEADERS=List.of("来源序号","行业类别","对象名称","负责人","联系电话","所属/管理单位","联系人2","联系电话2","联系人3","联系电话3","场所类别","详细地址","所属网格","风险等级","对象编码","经度","纬度","坐标系","资料日期","来源文件","备注");
    private static final LinkedHashMap<String,String> EXTRA=new LinkedHashMap<>();
    private static final ObjectMapper JSON=new ObjectMapper();
    private static final Map<String,String> ROLES=Map.of("import_responsible","负责人","principal","主要负责人","onsite_manager","现场负责人","legal_representative","法定代表人","fire_safety_manager","消防安全管理人","import_contact","联系人");
    static {
        String[][] fields={{"main_risk_sources","主要风险源"},{"credit_code","统一社会信用代码"},{"community_name","所属社区"},{"employee_count","企业人数"},{"building_area_m2","建筑面积（原值）"},{"resident_elderly_count","居住老人数"},{"disabled_elderly_count","失能老人数"},{"highrise_building_count","高层建筑楼栋数"},{"passenger_flow_raw","客流量原文"},{"mini_fire_station_equipment","微型消防站器材"},{"emergency_team_count","应急消防队伍人数"},{"location_status","定位状态"},{"coordinate_source","坐标来源"},{"matched_address","匹配地址"},{"normalized_address","规范地址"},{"adcode","行政区划代码"},{"amap_poi_id","高德POI标识"},{"location_checked_by","定位核验人员编号"},{"location_checked_at","定位核验时间"},{"dept_id","监管部门编号"},{"supervisor_user_id","监管人员编号"},{"grid_id","网格编号"},{"revision","资料版本"},{"create_by","创建人"},{"create_time","创建时间"},{"update_by","更新人"},{"update_time","更新时间"}};
        for(var field:fields) EXTRA.put(field[0],field[1]);
    }
    private FirePlaceExcel() { }

    public static void template(OutputStream output)throws IOException {
        try(var book=new XSSFWorkbook()) {
            var sheet=prepare(book,HEADERS);
            var helper=sheet.getDataValidationHelper();
            var labels=List.of("industry","highrise","commercial","elderly").stream().map(FirePlaceImportParser.LABELS::get).toArray(String[]::new);
            var validation=helper.createValidation(helper.createExplicitListConstraint(labels),new CellRangeAddressList(1,2000,10,10));
            validation.setShowErrorBox(true);sheet.addValidationData(validation);book.write(output);
        }
    }

    public static void write(FirePlaceExportService.Snapshot data,OutputStream output)throws IOException {
        if(data.places().size()>1_048_575) throw new ServiceException("场所数量超过Excel单表行数上限，请联系管理员分批导出");
        int contactCount=Math.max(3,data.contacts().values().stream().mapToInt(List::size).max().orElse(0));
        var headers=new ArrayList<>(HEADERS);headers.addAll(EXTRA.values());
        for(int n=1;n<=contactCount;n++) {
            if(n>3) { headers.add("联系人"+n);headers.add("联系电话"+n); }
            headers.add("联系人"+n+"类型");headers.add("联系人"+n+"备注");
        }
        try(var book=new SXSSFWorkbook(200)) {
            var sheet=prepare(book,headers);
            var numeric=book.createCellStyle();numeric.cloneStyleFrom(sheet.getColumnStyle(0));numeric.setDataFormat(book.createDataFormat().getFormat("0.#######"));
            int line=1;
            for(var place:data.places()) {
                var source=source(place.get("raw_data"));
                var contacts=data.contacts().getOrDefault(place.get("place_id").toString(),List.of());
                var values=new ArrayList<Object>(Arrays.asList(place.get("source_serial"),place.get("industry_category"),place.get("name"),contact(contacts,0,"contact_name"),contact(contacts,0,"phone"),place.get("management_company"),contact(contacts,1,"contact_name"),contact(contacts,1,"phone"),contact(contacts,2,"contact_name"),contact(contacts,2,"phone"),FirePlaceImportParser.LABELS.getOrDefault(text(place.get("place_type")),"government".equals(place.get("place_type"))?"机关单位":text(place.get("place_type"))),place.get("address"),place.getOrDefault("grid_id",source.get("所属网格")),place.get("risk_level"),text(place.get("place_id")),place.get("longitude"),place.get("latitude"),place.get("coordinate_system"),source.get("资料日期"),source.getOrDefault("来源文件",place.get("source_file")),place.get("remark")));
                for(var key:EXTRA.keySet()) values.add(display(key,place.get(key)));
                for(int n=0;n<contactCount;n++) {
                    if(n>2) { values.add(contact(contacts,n,"contact_name"));values.add(contact(contacts,n,"phone")); }
                    String role=text(contact(contacts,n,"contact_role"));values.add(ROLES.getOrDefault(role,role));values.add(contact(contacts,n,"remark"));
                }
                var row=sheet.createRow(line++);row.setHeightInPoints(30);
                for(int col=0;col<values.size();col++) {
                    var cell=row.createCell(col);Object value=values.get(col);
                    // Identifiers and telephone numbers are always text, including long IDs and leading zeros.
                    if((col==15||col==16||value instanceof Number && col>=HEADERS.size()) && value instanceof Number number && !isIdentifier(headers.get(col))) {
                        cell.setCellStyle(numeric);cell.setCellValue(number.doubleValue());
                    } else { cell.setCellStyle(sheet.getColumnStyle(col));cell.setCellValue(text(value)); }
                }
            }
            sheet.setAutoFilter(new CellRangeAddress(0,Math.max(0,line-1),0,headers.size()-1));
            book.write(output);
        }
    }

    private static boolean isIdentifier(String label) { return label.endsWith("编号")||label.equals("资料版本"); }
    private static Sheet prepare(Workbook book,List<String> headers) {
        book.getFontAt(0).setFontName("等线");book.getFontAt(0).setFontHeightInPoints((short)10);
        var sheet=book.createSheet("监管对象");sheet.createFreezePane(0,1);
        var text=book.createCellStyle();text.setDataFormat(book.createDataFormat().getFormat("@"));text.setVerticalAlignment(VerticalAlignment.CENTER);text.setWrapText(true);
        var headerStyle=book.createCellStyle();headerStyle.cloneStyleFrom(text);headerStyle.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        var font=book.createFont();font.setFontName("等线");font.setFontHeightInPoints((short)10);font.setBold(true);headerStyle.setFont(font);
        var header=sheet.createRow(0);header.setHeightInPoints(30);
        for(int col=0;col<headers.size();col++) {
            String name=headers.get(col);var cell=header.createCell(col);cell.setCellValue(name);cell.setCellStyle(headerStyle);
            sheet.setColumnWidth(col,(name.contains("地址")||name.equals("对象名称")||name.equals("主要风险源")||name.equals("备注")?42:22)*256);sheet.setDefaultColumnStyle(col,text);
        }
        sheet.setDefaultRowHeightInPoints(30);sheet.getPrintSetup().setLandscape(true);
        sheet.setRepeatingRows(new CellRangeAddress(0,0,-1,-1));
        return sheet;
    }
    private static Object display(String key,Object value) {
        if(value==null) return null;
        if(key.equals("location_status")) return Map.of("pending","待定位","review","待核验","confirmed","已核验","failed","定位失败").getOrDefault(text(value),text(value));
        if(key.equals("coordinate_source")) return Map.of("amap_geocode","高德地址解析","manual","人工维护","imported","导入坐标").getOrDefault(text(value),text(value));
        return value;
    }
    private static Object contact(List<Map<String,Object>> contacts,int index,String key) { return index<contacts.size()?contacts.get(index).get(key):null; }
    private static String text(Object value) {
        if(value==null) return "";
        if(value instanceof LocalDateTime time) return time.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
        if(value instanceof java.sql.Timestamp time) return text(time.toLocalDateTime());
        if(value instanceof BigDecimal number) return number.toPlainString();
        return value.toString();
    }
    private static Map<String,Object> source(Object raw) {
        if(raw==null) return Map.of();
        var json=JSON.readTree(raw.toString());var fields=json.get("fields");var values=new LinkedHashMap<String,Object>();
        for(String key:List.of("所属网格","资料日期","来源文件")) {
            if(fields!=null && fields.hasNonNull(key) && !fields.get(key).asText().isBlank()) values.put(key,fields.get(key).asText());
            var cells=json.get("cells");
            if(!values.containsKey(key)&&cells!=null&&cells.isArray()) for(var cell:cells)
                if(key.equals(cell.path("header").asText())&&cell.hasNonNull("value")) { values.put(key,cell.get("value").asText());break; }
        }
        return values;
    }
}
