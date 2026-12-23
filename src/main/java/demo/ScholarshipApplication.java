package demo;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.*;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@SpringBootApplication @RestController @RequestMapping("/api")
public class ScholarshipApplication {
 private static final Map<String,List<String>> FIELDS=Map.of(
  "scholarship_types",List.of("name","description"),
  "scholarships",List.of("type_id","name","amount","quota","deadline","description","status"),
  "applications",List.of("scholarship_id","applicant","student_no","department","reason","submitted_on"),
  "achievements",List.of("student_name","title","category","content","published_on"),
  "policies",List.of("title","category","content","published_on","publisher"),
  "system_notices",List.of("title","audience","content")
 );
 private final JdbcTemplate db;
 public ScholarshipApplication(JdbcTemplate db){this.db=db;}
 public static void main(String[] args){SpringApplication.run(ScholarshipApplication.class,args);}
 @GetMapping("/{module}") List<Map<String,Object>> list(@PathVariable String module){fields(module);return db.queryForList("SELECT * FROM "+module+" ORDER BY id DESC");}
 @PostMapping("/{module}") @ResponseStatus(HttpStatus.CREATED) void create(@PathVariable String module,@RequestBody Map<String,Object> input){List<String> cols=fields(module);List<Object> vals=new ArrayList<>();for(String c:cols)vals.add(validate(c,input.get(c)));verifyReference(cols,vals);String marks=String.join(",",Collections.nCopies(cols.size(),"?"));db.update("INSERT INTO "+module+" ("+String.join(",",cols)+") VALUES ("+marks+")",vals.toArray());}
 @PutMapping("/{module}/{id}") void edit(@PathVariable String module,@PathVariable long id,@RequestBody Map<String,Object> input){if(module.equals("applications")||module.equals("system_notices"))throw error(HttpStatus.METHOD_NOT_ALLOWED,"申请状态和通知记录保留历史");List<String> cols=fields(module);List<Object> vals=new ArrayList<>();for(String c:cols)vals.add(validate(c,input.get(c)));verifyReference(cols,vals);vals.add(id);String set=String.join(",",cols.stream().map(c->c+"=?").toList());if(db.update("UPDATE "+module+" SET "+set+" WHERE id=?",vals.toArray())==0)throw error(HttpStatus.NOT_FOUND,"记录不存在");}
 @DeleteMapping("/{module}/{id}") @ResponseStatus(HttpStatus.NO_CONTENT) void delete(@PathVariable String module,@PathVariable long id){if(module.equals("applications")||module.equals("system_notices"))throw error(HttpStatus.METHOD_NOT_ALLOWED,"申请和通知记录保留历史");fields(module);if(db.update("DELETE FROM "+module+" WHERE id=?",id)==0)throw error(HttpStatus.NOT_FOUND,"记录不存在");}
 @PostMapping("/applications/{id}/approve") @Transactional void approve(@PathVariable long id){Map<String,Object> app=application(id);if(!"pending".equals(app.get("status")))throw error(HttpStatus.CONFLICT,"申请已经处理");int seats=db.update("UPDATE scholarships SET approved_count=approved_count+1 WHERE id=? AND approved_count<quota",app.get("scholarship_id"));if(seats==0)throw error(HttpStatus.CONFLICT,"名额已满");if(db.update("UPDATE applications SET status='approved' WHERE id=? AND status='pending'",id)==0)throw error(HttpStatus.CONFLICT,"申请已经处理");}
 @PostMapping("/applications/{id}/reject") void reject(@PathVariable long id){if(db.update("UPDATE applications SET status='rejected' WHERE id=? AND status='pending'",id)==0)throw error(HttpStatus.CONFLICT,"申请不存在或已经处理");}
 private Map<String,Object> application(long id){try{return db.queryForMap("SELECT * FROM applications WHERE id=?",id);}catch(Exception e){throw error(HttpStatus.NOT_FOUND,"申请不存在");}}
 private void verifyReference(List<String> cols,List<Object> vals){for(int i=0;i<cols.size();i++)if(cols.get(i).equals("type_id")){if(db.queryForList("SELECT id FROM scholarship_types WHERE id=?",vals.get(i)).isEmpty())throw error(HttpStatus.BAD_REQUEST,"奖助类型不存在");}else if(cols.get(i).equals("scholarship_id")){if(db.queryForList("SELECT id FROM scholarships WHERE id=?",vals.get(i)).isEmpty())throw error(HttpStatus.BAD_REQUEST,"奖助项目不存在");}}
 private List<String> fields(String m){List<String> f=FIELDS.get(m);if(f==null)throw error(HttpStatus.NOT_FOUND,"模块不存在");return f;}
 private Object validate(String c,Object v){if(c.endsWith("_on")||c.equals("deadline"))return date(v);if(c.endsWith("_id"))return identifier(v);if(c.equals("amount")){try{BigDecimal n=new BigDecimal(String.valueOf(v));if(n.signum()>=0&&n.scale()<=2)return n;}catch(NumberFormatException ignored){}throw error(HttpStatus.BAD_REQUEST,"金额须为非负数且最多两位小数");}if(c.equals("quota")){try{int n=Integer.parseInt(String.valueOf(v));if(n>0&&n<=100000)return n;}catch(NumberFormatException ignored){}throw error(HttpStatus.BAD_REQUEST,"名额须为正整数");}int max=switch(c){case "content","description","reason"->2000;case "title","name"->150;case "student_no"->40;default->120;};if(v instanceof String s&&!s.isBlank()&&s.strip().length()<=max)return s.strip();throw error(HttpStatus.BAD_REQUEST,"必填文本为空或长度超限");}
 private long identifier(Object v){try{long id=Long.parseLong(String.valueOf(v));if(id>0)return id;}catch(NumberFormatException ignored){}throw error(HttpStatus.BAD_REQUEST,"请选择有效关联记录");}
 private LocalDate date(Object v){try{return LocalDate.parse(String.valueOf(v));}catch(DateTimeParseException e){throw error(HttpStatus.BAD_REQUEST,"日期格式无效");}}
 private ResponseStatusException error(HttpStatus s,String m){return new ResponseStatusException(s,m);}
 @ExceptionHandler(ResponseStatusException.class) ResponseEntity<Map<String,String>> problem(ResponseStatusException e){return ResponseEntity.status(e.getStatus()).body(Map.of("error",e.getReason()));}
 @ExceptionHandler(DataIntegrityViolationException.class) @ResponseStatus(HttpStatus.CONFLICT) Map<String,String> conflict(){return Map.of("error","关联记录不存在或数据库约束不满足");}
}
