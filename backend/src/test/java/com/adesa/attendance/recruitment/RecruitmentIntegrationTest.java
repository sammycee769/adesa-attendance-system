package com.adesa.attendance.recruitment;
import java.util.*;import java.time.*;import java.nio.charset.StandardCharsets;import java.sql.*;
import org.junit.jupiter.api.*;import org.springframework.boot.test.context.SpringBootTest;import org.springframework.beans.factory.annotation.Autowired;import org.springframework.test.context.DynamicPropertyRegistry;import org.springframework.test.context.DynamicPropertySource;import org.springframework.jdbc.core.JdbcTemplate;import org.testcontainers.containers.PostgreSQLContainer;import org.testcontainers.junit.jupiter.*;
import com.adesa.attendance.security.AuthenticatedEmployee;import com.adesa.attendance.employee.EmployeeRole;import com.adesa.attendance.enterprise.NotificationCentre;import static org.assertj.core.api.Assertions.*;
@SpringBootTest @Testcontainers(disabledWithoutDocker=true)
class RecruitmentIntegrationTest {
 @Container static final PostgreSQLContainer<?> PG=new PostgreSQLContainer<>("postgres:16-alpine").withDatabaseName("enterprise_test").withUsername("enterprise_owner").withPassword("synthetic_container_password");
 static final String KEY="synthetic-recruitment-integration-key";static final UUID ADMIN=UUID.randomUUID(),HR=UUID.randomUUID(),EMPLOYEE=UUID.randomUUID();
 @DynamicPropertySource static void properties(DynamicPropertyRegistry properties)throws Exception{
  try(var connection=DriverManager.getConnection(PG.getJdbcUrl(),PG.getUsername(),PG.getPassword());var statement=connection.createStatement()){statement.execute("create role enterprise_app login nosuperuser nobypassrls password 'synthetic_app_password'");statement.execute("grant all on schema public to enterprise_app");statement.execute("grant create on database enterprise_test to enterprise_app");}
  properties.add("spring.datasource.url",PG::getJdbcUrl);properties.add("spring.datasource.username",()->"enterprise_app");properties.add("spring.datasource.password",()->"synthetic_app_password");properties.add("enterprise.enabled",()->"true");properties.add("enterprise.demo",()->"true");properties.add("enterprise.recruitment.enabled",()->"true");properties.add("enterprise.recruitment.public-key",()->KEY);properties.add("enterprise.recruitment.encryption-key",()->Base64.getEncoder().encodeToString(new byte[32]));properties.add("enterprise.mail.enabled",()->"false");properties.add("enterprise.mail.live-approved",()->"false");properties.add("adesa.mail.provider",()->"smtp");properties.add("adesa.mail.host",()->"");properties.add("adesa.bootstrap.admin.email",()->"");properties.add("adesa.bootstrap.admin.password",()->"");
 }
 @Autowired RecruitmentService service;@Autowired NotificationCentre notices;@Autowired JdbcTemplate db;
 @BeforeEach void accounts(){for(var item:Map.of(ADMIN,"ADMIN",HR,"HR",EMPLOYEE,"EMPLOYEE").entrySet())db.update("insert into employees(id,employee_number,full_name,email,password_hash,role,is_active) values(?,?,?,?,?,?,true) on conflict(id) do nothing",item.getKey(),"ENT-"+item.getValue(),"Synthetic "+item.getValue(),item.getValue().toLowerCase(Locale.ROOT)+"@enterprise.example.test","not-a-real-password",item.getValue());}
 private AuthenticatedEmployee actor(UUID id,EmployeeRole role){return new AuthenticatedEmployee(id,"synthetic@enterprise.example.test","Synthetic",role);}
 private Map<String,Object> vacancy(String subsidiary,String status){var data=RecruitmentRulesTest.vacancy();data.put("subsidiary",subsidiary);data.put("title","Synthetic vacancy "+UUID.randomUUID().toString().substring(0,8));data.put("status",status);data.put("opens_at",Instant.now().minusSeconds(60).toString());return service.saveVacancy(actor(ADMIN,EmployeeRole.ADMIN),null,data);}
 private String proof(UUID id)throws Exception{String value=id+":"+(Instant.now().getEpochSecond()-5)+":"+UUID.randomUUID();var mac=javax.crypto.Mac.getInstance("HmacSHA256");mac.init(new javax.crypto.spec.SecretKeySpec(KEY.getBytes(StandardCharsets.UTF_8),"HmacSHA256"));return Base64.getUrlEncoder().withoutPadding().encodeToString(value.getBytes(StandardCharsets.UTF_8))+"."+Base64.getUrlEncoder().withoutPadding().encodeToString(mac.doFinal(value.getBytes(StandardCharsets.UTF_8)));}
 private byte[] cv()throws Exception{var bytes=new java.io.ByteArrayOutputStream();var document=new com.lowagie.text.Document();com.lowagie.text.pdf.PdfWriter.getInstance(document,bytes);document.open();document.add(new com.lowagie.text.Paragraph("Synthetic integration CV; no real applicant."));document.close();return bytes.toByteArray();}
 private Map<String,Object> application(UUID vacancy)throws Exception{var input=RecruitmentRulesTest.candidate();input.put("email",UUID.randomUUID()+"@enterprise.example.test");input.put("form_proof",proof(vacancy));input.put("cv_name","Synthetic_CV.pdf");input.put("cv_data",Base64.getEncoder().encodeToString(cv()));return input;}
 @Test void registrationIsAtomicEncryptedQuarantinedAndDeduplicated()throws Exception{UUID vacancy=(UUID)vacancy("ADESA Energy","PUBLISHED").get("id");var input=application(vacancy);var receipt=service.submit(vacancy,input);var row=db.queryForMap("select * from enterprise_private.candidate where reference=?",receipt.get("reference"));UUID id=(UUID)row.get("id");assertThat(new String((byte[])row.get("cv_bytes"),0,4,StandardCharsets.US_ASCII)).isNotEqualTo("%PDF");assertThat(row.get("scan_status")).isEqualTo("QUARANTINED");assertThat(db.queryForObject("select count(*) from enterprise_private.mail_outbox where candidate_id=?",Integer.class,id)).isGreaterThanOrEqualTo(2);assertThatThrownBy(()->service.submit(vacancy,input)).hasMessageContaining("already exists");assertThatThrownBy(()->service.cv(actor(ADMIN,EmployeeRole.ADMIN),id)).hasMessageContaining("quarantined");assertThat(notices.inbox(ADMIN,"","RECRUITMENT",false,0).get("unread")).isNotNull();}
 @Test void subsidiaryPermissionsAndPrivateDownloadsAreEnforced()throws Exception{UUID vacancy=(UUID)vacancy("ADESA Media","PUBLISHED").get("id");var result=service.submit(vacancy,application(vacancy));UUID id=db.queryForObject("select id from enterprise_private.candidate where reference=?",UUID.class,result.get("reference"));service.grant(actor(ADMIN,EmployeeRole.ADMIN),HR,"ADESA Energy",true);assertThatThrownBy(()->service.profile(actor(HR,EmployeeRole.HR),id)).hasMessageContaining("not granted");assertThatThrownBy(()->service.profile(actor(EMPLOYEE,EmployeeRole.EMPLOYEE),id)).hasMessageContaining("not granted");service.grant(actor(ADMIN,EmployeeRole.ADMIN),HR,"ADESA Media",true);assertThat(service.profile(actor(HR,EmployeeRole.HR),id)).containsKey("history");db.update("update enterprise_private.candidate set scan_status='CLEAN',scan_note='Synthetic integration scan result',scan_at=now() where id=?",id);assertThat((byte[])service.cv(actor(HR,EmployeeRole.HR),id).get("bytes")).startsWith("%PDF".getBytes(StandardCharsets.US_ASCII));service.grant(actor(ADMIN,EmployeeRole.ADMIN),HR,"ADESA Media",false);assertThatThrownBy(()->service.cv(actor(HR,EmployeeRole.HR),id)).hasMessageContaining("not granted");}
 @Test void draftsAndFutureVacanciesNeverAcceptPublicApplications()throws Exception{UUID draft=(UUID)vacancy("ADESA Energy","DRAFT").get("id");assertThatThrownBy(()->service.publicVacancy(draft, false)).hasMessageContaining("not accepting");var future=vacancy("ADESA Energy","PUBLISHED");future.put("opens_at",Instant.now().plusSeconds(86400).toString());future.put("closes_at",Instant.now().plusSeconds(172800).toString());service.saveVacancy(actor(ADMIN,EmployeeRole.ADMIN),(UUID)future.get("id"),future);assertThatThrownBy(()->service.submit((UUID)future.get("id"),application((UUID)future.get("id")))).hasMessageContaining("not accepting");}
 @Test void appliedVacancyCannotMoveAcrossSubsidiaries() throws Exception {
  var vacancy=vacancy("ADESA Energy","PUBLISHED");
  UUID id=(UUID)vacancy.get("id");
  service.submit(id,application(id));
  vacancy.put("subsidiary","ADESA Media");
  vacancy.put("opens_at",Instant.now().minusSeconds(60).toString());
  vacancy.put("closes_at",Instant.now().plusSeconds(3600).toString());
  assertThatThrownBy(()->service.saveVacancy(actor(ADMIN,EmployeeRole.ADMIN),id,vacancy))
    .hasMessageContaining("cannot move to another subsidiary");
 }

 @Test void candidateMessageRetryCreatesOneOutboxItemAndAuditEvent() throws Exception {
  UUID vacancy=(UUID)vacancy("ADESA Energy","PUBLISHED").get("id");
  var receipt=service.submit(vacancy,application(vacancy));
  UUID candidate=db.queryForObject("select id from enterprise_private.candidate where reference=?",UUID.class,receipt.get("reference"));
  var input=Map.<String,Object>of("subject","Fictional interview update","body","Synthetic message","event_key","same-attempt");
  service.communicate(actor(ADMIN,EmployeeRole.ADMIN),candidate,input);
  service.communicate(actor(ADMIN,EmployeeRole.ADMIN),candidate,input);
  assertThat(db.queryForObject("select count(*) from enterprise_private.mail_outbox where candidate_id=? and subject=?",Integer.class,candidate,input.get("subject"))).isEqualTo(1);
  assertThat(db.queryForObject("select count(*) from enterprise_private.recruitment_history where candidate_id=? and action='COMMUNICATION_QUEUED'",Integer.class,candidate)).isEqualTo(1);
 }

 @Test void schedulingUpdatesStatusAndQueuesOneInvitation() throws Exception {
  UUID vacancy=(UUID)vacancy("ADESA Energy","PUBLISHED").get("id");
  var receipt=service.submit(vacancy,application(vacancy));
  UUID candidate=db.queryForObject("select id from enterprise_private.candidate where reference=?",UUID.class,receipt.get("reference"));
  var input=Map.<String,Object>of("starts_at",Instant.now().plusSeconds(3600).toString(),
    "duration_minutes",30,"location","Fictional boardroom","details","Bring a sample portfolio",
    "email_subject","Reviewed invitation","email_message","We look forward to meeting you.",
    "email_closing","Regards, HR");
  var admin=actor(ADMIN,EmployeeRole.ADMIN);
  service.interview(admin,candidate,input);
  assertThat(service.profile(admin,candidate).get("status")).isEqualTo("INTERVIEW_SCHEDULED");
  assertThatThrownBy(()->service.interview(admin,candidate,input)).hasMessageContaining("already scheduled");
  var messages=db.queryForList("select body from enterprise_private.mail_outbox where candidate_id=? and subject='Reviewed invitation'",String.class,candidate);
  assertThat(messages).singleElement().asString().contains("We look forward to meeting you.", "Fictional boardroom", "Regards, HR");
 }
}
