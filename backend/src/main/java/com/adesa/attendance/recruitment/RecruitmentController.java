package com.adesa.attendance.recruitment;
import java.util.*;import java.time.LocalDate;import java.nio.charset.StandardCharsets;import java.security.MessageDigest;
import java.io.IOException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.adesa.attendance.security.AuthenticatedEmployee;import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;import org.springframework.core.env.Environment;import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;import org.springframework.security.core.Authentication;import org.springframework.web.bind.annotation.*;import org.springframework.http.*;import org.springframework.web.server.ResponseStatusException;
@RestController @RequestMapping("/api/v1/recruitment") @ConditionalOnProperty(name={"enterprise.enabled","enterprise.recruitment.enabled"},havingValue="true")
public class RecruitmentController {
 private static final int MAX_APPLICATION_BYTES = 4_400_000;
 private final RecruitmentService service;private final String key;private final ObjectMapper mapper;private final Environment environment;
 @Value("${enterprise.demo:false}") private boolean demo;
 @Value("${enterprise.recruitment.applications.enabled:false}") private boolean applicationsEnabled;
 @Value("${enterprise.recruitment.scanning.enabled:false}") private boolean scanningEnabled;
 private boolean applicationsOpen() {
  return applicationsEnabled && (scanningEnabled || (demo && environment.matchesProfiles("enterprise-local")));
 }
 @Value("${enterprise.recruitment.mail.from:ridwan@adesahq.com}") private String hrMailbox;
 public RecruitmentController(RecruitmentService service,ObjectMapper mapper,Environment environment,@Value("${enterprise.recruitment.public-key:}")String key){this.service=service;this.mapper=mapper;this.key=key;this.environment=environment;}
 private AuthenticatedEmployee actor(Authentication auth){return AuthenticatedEmployee.from(auth);}
 private void gateway(HttpServletRequest request){String sent=request.getHeader("X-Recruitment-Gateway");if(key.length()<32||sent==null||!MessageDigest.isEqual(key.getBytes(StandardCharsets.UTF_8),sent.getBytes(StandardCharsets.UTF_8)))throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Use the official ADESA careers page");service.rate(String.valueOf(request.getHeader("X-Recruitment-Client"))+":"+request.getMethod(),request.getMethod().equals("GET")?120:6);}
 @GetMapping("/public/vacancies") public List<Map<String,Object>> published(@RequestParam(defaultValue="")String subsidiary,@RequestParam(defaultValue="")String search,HttpServletRequest request){gateway(request);return service.published(subsidiary,search);}
 @GetMapping("/public/vacancies/{id}") public Map<String,Object> published(@PathVariable UUID id,HttpServletRequest request){gateway(request);return service.publicVacancy(id, applicationsOpen());}
 @PostMapping(value="/public/vacancies/{id}/applications",consumes=MediaType.APPLICATION_JSON_VALUE)
 public Map<String,Object> submit(@PathVariable UUID id,HttpServletRequest request){
  gateway(request);
  if (!applicationsOpen()) {
   throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Applications are not open yet");
  }
  Map<String,Object> input = applicationBody(request);
  if(demo)RecruitmentRules.check(String.valueOf(input.get("email")).toLowerCase(Locale.ROOT).endsWith(".test"),"Use a fictional .test email in the local demonstration");
  return service.submit(id,input);
 }
 private Map<String,Object> applicationBody(HttpServletRequest request) {
  if(request.getContentLengthLong()>MAX_APPLICATION_BYTES)
   throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE,"The application exceeds the allowed upload size");
  try {
   byte[] bytes=request.getInputStream().readNBytes(MAX_APPLICATION_BYTES+1);
   if(bytes.length>MAX_APPLICATION_BYTES)
    throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE,"The application exceeds the allowed upload size");
   Map<String,Object> input=mapper.readValue(bytes,new TypeReference<Map<String,Object>>(){});
   if(input!=null)return input;
  } catch(IOException ignored) {
   // Report invalid input without logging applicant content.
  }
  throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Enter a valid application");
 }
 @GetMapping("/access") public Map<String,Object> access(Authentication auth){return service.access(actor(auth));}
 @GetMapping("/access/grants") public List<Map<String,Object>> grants(Authentication auth){return service.grants(actor(auth));}
 @PutMapping("/access/grants/{employee}") public void grants(Authentication auth,@PathVariable UUID employee,@RequestBody Map<String,Object> input){service.grant(actor(auth),employee,RecruitmentRules.text(input,"subsidiary",100,true),Boolean.TRUE.equals(input.get("enabled")));}
 @GetMapping("/vacancies") public List<Map<String,Object>> vacancies(Authentication auth){return service.vacancies(actor(auth));}
 @PostMapping("/vacancies") public Map<String,Object> create(Authentication auth,@RequestBody Map<String,Object> input){return service.saveVacancy(actor(auth),null,input);}
 @PutMapping("/vacancies/{id}") public Map<String,Object> update(Authentication auth,@PathVariable UUID id,@RequestBody Map<String,Object> input){return service.saveVacancy(actor(auth),id,input);}
 @GetMapping("/applications") public Map<String,Object> applications(Authentication auth,@RequestParam(defaultValue="")String search,@RequestParam(defaultValue="")String subsidiary,@RequestParam(defaultValue="")String status,@RequestParam(required=false)UUID vacancy,@RequestParam(required=false)LocalDate from,@RequestParam(required=false)LocalDate to,@RequestParam(defaultValue="0")int page){return service.applications(actor(auth),search,subsidiary,status,vacancy,from,to,page);}
 @GetMapping("/applications/export.csv") public ResponseEntity<byte[]> export(Authentication auth,@RequestParam(defaultValue="")String search,@RequestParam(defaultValue="")String subsidiary,@RequestParam(defaultValue="")String status,@RequestParam(required=false)UUID vacancy,@RequestParam(required=false)LocalDate from,@RequestParam(required=false)LocalDate to){return ResponseEntity.ok().header("Cache-Control","no-store").header("Content-Disposition","attachment; filename=\"adesa-recruitment.csv\"").contentType(MediaType.parseMediaType("text/csv;charset=UTF-8")).body(service.export(actor(auth),search,subsidiary,status,vacancy,from,to));}
 @GetMapping("/applications/{id}") public Map<String,Object> profile(Authentication auth,@PathVariable UUID id){return service.profile(actor(auth),id);}
 @PutMapping("/applications/{id}/status") public void status(Authentication auth,@PathVariable UUID id,@RequestBody Map<String,Object> input){service.status(actor(auth),id,RecruitmentRules.text(input,"status",40,true),RecruitmentRules.text(input,"reason",5000,false));}
 @PostMapping("/applications/{id}/notes") public void note(Authentication auth,@PathVariable UUID id,@RequestBody Map<String,Object> input){service.note(actor(auth),id,RecruitmentRules.text(input,"body",10000,true));}
 @PostMapping("/applications/{id}/interviews/preview") public Map<String,Object> interviewPreview(Authentication auth,@PathVariable UUID id,@RequestBody Map<String,Object> input){return service.interviewPreview(actor(auth),id,input,hrMailbox);}
 @PostMapping("/applications/{id}/interviews") public void interview(Authentication auth,@PathVariable UUID id,@RequestBody Map<String,Object> input){service.interview(actor(auth),id,input);}
 @PostMapping("/applications/{id}/communications") public void communication(Authentication auth,@PathVariable UUID id,@RequestBody Map<String,Object> input){service.communicate(actor(auth),id,input);}
 @GetMapping("/applications/{id}/cv") public ResponseEntity<byte[]> cv(Authentication auth,@PathVariable UUID id){var cv=service.cv(actor(auth),id);String name=cv.get("name").toString().replaceAll("[^A-Za-z0-9._-]","_");return ResponseEntity.ok().header("Cache-Control","no-store").header("X-Content-Type-Options","nosniff").header("Content-Disposition","attachment; filename=\""+name+"\"").contentType(MediaType.parseMediaType(cv.get("type").toString())).body((byte[])cv.get("bytes"));}
}
