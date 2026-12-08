package com.adesa.attendance.recruitment;
import java.util.*;import org.junit.jupiter.api.*;import org.springframework.context.annotation.*;import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;import org.springframework.mock.web.MockServletContext;import org.springframework.web.servlet.config.annotation.EnableWebMvc;import org.springframework.test.web.servlet.MockMvc;import org.springframework.test.web.servlet.setup.MockMvcBuilders;import org.springframework.core.env.MapPropertySource;import org.springframework.jdbc.core.JdbcTemplate;
import com.adesa.attendance.security.*;import com.adesa.attendance.config.*;import com.adesa.attendance.employee.*;import com.adesa.attendance.enterprise.NotificationCentre;import com.fasterxml.jackson.databind.ObjectMapper;import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;import org.springframework.security.core.authority.SimpleGrantedAuthority;
import static org.mockito.Mockito.*;import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
class RecruitmentHttpAccessTest {
 static AnnotationConfigWebApplicationContext context;static MockMvc http;static final UUID ID=UUID.fromString("00000000-0000-0000-0000-000000000005");
 @BeforeAll static void setup(){context=new AnnotationConfigWebApplicationContext();context.setServletContext(new MockServletContext());context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("test",Map.of("enterprise.enabled","true","enterprise.recruitment.enabled","true","enterprise.recruitment.public-key","synthetic-local-recruitment-gateway-key")));context.register(Config.class);context.refresh();http=MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();}
 @AfterAll static void close(){context.close();}
 static org.springframework.test.web.servlet.request.RequestPostProcessor as(EmployeeRole role){var principal=new AuthenticatedEmployee(UUID.randomUUID(),"synthetic@example.test","Synthetic",role);return authentication(new UsernamePasswordAuthenticationToken(principal,"",List.of(new SimpleGrantedAuthority("ROLE_"+role))));}
 @Test void anonymousCannotReadCandidateOrCv()throws Exception{for(String suffix:List.of("","/cv"))http.perform(get("/api/v1/recruitment/applications/"+ID+suffix)).andExpect(status().isUnauthorized());}
 @Test void ungrantedEmployeeHrAndItRolesCannotReadCandidateOrCv()throws Exception{for(var role:List.of(EmployeeRole.EMPLOYEE,EmployeeRole.HR,EmployeeRole.IT_ADMIN))for(String suffix:List.of("","/cv"))http.perform(get("/api/v1/recruitment/applications/"+ID+suffix).with(as(role))).andExpect(status().isForbidden());}
 @Test void administratorStillCannotDownloadQuarantinedCv()throws Exception{http.perform(get("/api/v1/recruitment/applications/"+ID+"/cv").with(as(EmployeeRole.ADMIN))).andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("quarantined")));}
 @Test void publicGatewayKeyAndStaffCsrfRemainRequired()throws Exception{http.perform(get("/api/v1/recruitment/public/vacancies")).andExpect(status().isForbidden());http.perform(post("/api/v1/recruitment/public/vacancies/"+ID+"/applications").contentType("application/json").content("{}")).andExpect(status().isForbidden());http.perform(post("/api/v1/recruitment/vacancies").with(as(EmployeeRole.ADMIN)).contentType("application/json").content("{}")).andExpect(status().isForbidden());}
 @Test void authenticatesBeforeReadingApplicationAndBoundsTheBody() throws Exception {
  String path="/api/v1/recruitment/public/vacancies/"+ID+"/applications";
  String key="synthetic-local-recruitment-gateway-key";
  http.perform(post(path).contentType("application/json").content("{")).andExpect(status().isForbidden());
  var controller = context.getBean(RecruitmentController.class);
  org.springframework.test.util.ReflectionTestUtils.setField(controller, "applicationsEnabled", true);
  org.springframework.test.util.ReflectionTestUtils.setField(controller, "scanningEnabled", true);
  try {
   http.perform(post(path).header("X-Recruitment-Gateway",key).contentType("application/json").content("{"))
     .andExpect(status().isBadRequest());
   http.perform(post(path).header("X-Recruitment-Gateway",key).contentType("application/json").content(new byte[4_400_001]))
     .andExpect(status().isPayloadTooLarge());
  } finally {
   org.springframework.test.util.ReflectionTestUtils.setField(controller, "applicationsEnabled", false);
   org.springframework.test.util.ReflectionTestUtils.setField(controller, "scanningEnabled", false);
  }
 }
 @Test void listingsArePublicButUploadsStayClosedWithoutScanning() throws Exception {
  String path = "/api/v1/recruitment/public/vacancies";
  String key = "synthetic-local-recruitment-gateway-key";
  http.perform(get(path).header("X-Recruitment-Gateway", key)).andExpect(status().isOk());
  http.perform(get(path + "/" + ID).header("X-Recruitment-Gateway", key))
    .andExpect(status().isOk()).andExpect(jsonPath("$.applications_open").value(false))
    .andExpect(jsonPath("$.form_proof").doesNotExist());
  var controller = context.getBean(RecruitmentController.class);
  for (boolean enabled : List.of(false, true)) {
   org.springframework.test.util.ReflectionTestUtils.setField(controller, "applicationsEnabled", enabled);
   try {
    http.perform(post(path + "/" + ID + "/applications").header("X-Recruitment-Gateway", key)
       .contentType("application/json").content(new byte[4_400_001]))
     .andExpect(status().isForbidden())
     .andExpect(jsonPath("$.message").value("Applications are not open yet"));
   } finally {
    org.springframework.test.util.ReflectionTestUtils.setField(controller, "applicationsEnabled", false);
   }
  }
 }
 @Test void reviewsPrivateInvitationWithoutQueueingIt() throws Exception {
  String path="/api/v1/recruitment/applications/"+ID+"/interviews/preview";
  String payload=context.getBean(ObjectMapper.class).writeValueAsString(Map.of(
    "starts_at",java.time.Instant.now().plusSeconds(3600).toString(),
    "duration_minutes",30,"location","Fictional boardroom"));
  var db=context.getBean(JdbcTemplate.class);
  clearInvocations(db);
  http.perform(post(path).with(as(EmployeeRole.HR)).with(csrf()).contentType("application/json").content(payload))
    .andExpect(status().isForbidden());
  http.perform(post(path).with(as(EmployeeRole.ADMIN)).with(csrf()).contentType("application/json").content(payload))
    .andExpect(status().isOk())
    .andExpect(jsonPath("$.from").value("ridwan@adesahq.com"))
    .andExpect(jsonPath("$.to").value("candidate@example.test"))
    .andExpect(jsonPath("$.details").value(org.hamcrest.Matchers.containsString("Fictional boardroom")));
  verify(db,never()).update(anyString(), any(Object[].class));
 }
 @Configuration @EnableWebMvc @Import({SecurityConfig.class,RecruitmentController.class,com.adesa.attendance.common.GlobalExceptionHandler.class,RecruitmentErrors.class,ApiAuthenticationEntryPoint.class,ApiAccessDeniedHandler.class,SecurityErrorWriter.class}) static class Config {
  @Bean JdbcTemplate db(){return mock(JdbcTemplate.class,call->{if(call.getMethod().getName().equals("queryForList")){String sql=call.getArgument(0);if(sql.equals("select * from enterprise_private.vacancy where id=?"))return List.of(Map.of(
      "id",ID,"status","PUBLISHED","questions","[]","opens_at",java.sql.Timestamp.from(java.time.Instant.now().minusSeconds(60)),
      "closes_at",java.sql.Timestamp.from(java.time.Instant.now().plusSeconds(60))));
     if(sql.contains("from enterprise_private.candidate c"))return List.of(new LinkedHashMap<>(Map.of("id",ID,"subsidiary","ADESA Energy","scan_status","QUARANTINED","email","candidate@example.test","first_name","Fictional","title","Engineering Associate","reference","REC-EXAMPLE")));return List.of();}if(call.getMethod().getName().equals("queryForObject")){Class<?> type=call.getArgument(1);if(type==Integer.class)return 0;if(type==Long.class)return 0L;if(type==String.class)return "";return null;}return org.mockito.Answers.RETURNS_DEFAULTS.answer(call);});}
  @Bean RecruitmentService service(JdbcTemplate db,ObjectMapper mapper){return new RecruitmentService(db,mapper,mock(NotificationCentre.class),new RecruitmentCvVault(Base64.getEncoder().encodeToString(new byte[32])),"synthetic-local-recruitment-gateway-key",2097152,"http://localhost:5180");}
  @Bean EmployeeRepository employees(){return mock(EmployeeRepository.class);}@Bean AuthProperties auth(){return new AuthProperties();}@Bean AccountProperties accounts(){return new AccountProperties();}@Bean ObjectMapper mapper(){return new ObjectMapper().findAndRegisterModules();}
 }
}
