package com.adesa.attendance.vendor;
import java.util.*;import java.time.*;import java.nio.charset.StandardCharsets;import org.junit.jupiter.api.*;import org.springframework.jdbc.core.JdbcTemplate;import org.springframework.jdbc.datasource.*;import org.springframework.transaction.interceptor.TransactionInterceptor;import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;import org.springframework.aop.framework.ProxyFactory;import org.springframework.core.io.ClassPathResource;import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;import org.springframework.security.core.authority.SimpleGrantedAuthority;import org.springframework.security.core.context.SecurityContextHolder;import com.fasterxml.jackson.databind.ObjectMapper;import com.adesa.attendance.employee.EmployeeRole;import com.adesa.attendance.security.AuthenticatedEmployee;import org.testcontainers.containers.PostgreSQLContainer;import org.testcontainers.junit.jupiter.*;import static org.assertj.core.api.Assertions.*;
@Testcontainers(disabledWithoutDocker=true)
class VendorIntegrationTest {
 @Container static PostgreSQLContainer<?> pg=new PostgreSQLContainer<>("postgres:16-alpine");
 VendorService service;VendorAdmin admin;JdbcTemplate db,privileged;final UUID employee=UUID.randomUUID();
 @BeforeEach void setup()throws Exception{
  var root=new DriverManagerDataSource(pg.getJdbcUrl(),pg.getUsername(),pg.getPassword());
  privileged=new JdbcTemplate(root);
  privileged.execute("drop schema if exists vendor_private cascade");
  privileged.execute("drop schema if exists enterprise_private cascade");
  privileged.execute("create table if not exists employees(id uuid primary key,email text,role text,is_active boolean,created_at timestamptz default now())");
  privileged.execute("delete from employees");
  privileged.update("insert into employees (id,email,role,is_active) values(?,'admin@example.test','ADMIN',true)",employee);
  privileged.update("insert into employees (id,email,role,is_active) values(?,'hr@example.test','HR',true)",UUID.randomUUID());
  privileged.execute("do $$ begin if not exists(select from pg_roles where rolname='vendor_app') then create role vendor_app login nosuperuser nobypassrls password 'vendor_test_only';end if;end $$");
  for (String migration : List.of("V22__private_vendor_management", "V22_1__vendor_data_protection_consent",
      "V23__enterprise_notifications_and_recruitment", "V25__vendor_link_issuer_notification")) {
   try (var connection = root.getConnection();
        var statement = connection.createStatement();
        var sql = new ClassPathResource("db/migration/" + migration + ".sql").getInputStream()) {
    statement.execute(new String(sql.readAllBytes(), StandardCharsets.UTF_8));
   }
  }
  privileged.execute("grant usage on schema vendor_private to vendor_app");privileged.execute("grant all on all tables in schema vendor_private to vendor_app");privileged.execute("grant all on all sequences in schema vendor_private to vendor_app");privileged.execute("grant select on employees to vendor_app");
  var ds=new DriverManagerDataSource(pg.getJdbcUrl(),"vendor_app","vendor_test_only");db=new JdbcTemplate(ds);var manager=new DataSourceTransactionManager(ds);var crypto=new VendorCrypto(Base64.getEncoder().encodeToString(new byte[32]));service=proxied(new VendorService(db,new ObjectMapper(),crypto,true,true,"","http://localhost:5180"),manager,VendorService.class);admin=proxied(new VendorAdmin(service,new VendorManagementAccess("")),manager,VendorAdmin.class);signIn(EmployeeRole.ADMIN);
 }
 private static <T>T proxied(T target,DataSourceTransactionManager manager,Class<T> type){var factory=new ProxyFactory(target);factory.setProxyTargetClass(true);factory.addAdvice(new TransactionInterceptor(manager,new AnnotationTransactionAttributeSource(false)));return type.cast(factory.getProxy());}
 private void signIn(EmployeeRole role){SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(new AuthenticatedEmployee(employee,role==EmployeeRole.ADMIN?"admin@example.test":"hr@example.test","Synthetic Staff",role),"",List.of(new SimpleGrantedAuthority("ROLE_"+role))));}
 private String link(String site){return String.valueOf(admin.createLink(Map.of("label","Integration link","kind","REUSABLE","subsidiary",site)).get("url")).split("#invite=")[1];}
 private String open(String token,String site){return String.valueOf(service.open(token,site,false).get("session"));}
 @AfterEach void clear(){SecurityContextHolder.clearContext();}
 @Test void submissionNotifiesOnlyTheLinkIssuerAndRetriesDoNotDuplicateIt() {
  UUID issuer = privileged.queryForObject("select id from employees where role='HR'", UUID.class);
  SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
      new AuthenticatedEmployee(issuer,"hr@example.test","Synthetic HR",EmployeeRole.HR), null,
      List.of(new SimpleGrantedAuthority("ROLE_HR"))));
  String session = open(link("ENERGY"), "ENERGY");
  assertThat(privileged.queryForObject("select count(*) from enterprise_private.notification", Integer.class)).isZero();
  var answers = VendorDemoFixtures.sample(0, "ENERGY");
  answers.remove("dataProtectionConsent");
  assertThatThrownBy(() -> service.submit(session, "ENERGY", answers)).hasMessageContaining("Privacy Notice");
  assertThat(privileged.queryForObject("select count(*) from enterprise_private.notification", Integer.class)).isZero();
  answers.put("dataProtectionConsent", true);
  service.submit(session, "ENERGY", answers);
  service.submit(session, "ENERGY", Map.of());
  var notices = privileged.queryForList("select recipient_id, destination from enterprise_private.notification");
  assertThat(notices).hasSize(1);
  assertThat(notices.getFirst().get("recipient_id")).isEqualTo(issuer);
  assertThat(notices.getFirst().get("destination")).isEqualTo("/vendors?application=" + admin.applications().getFirst().get("id"));
  assertThat(db.queryForObject("select has_schema_privilege(current_user,'enterprise_private','USAGE')", Boolean.class)).isFalse();
 }
 @Test void completeConsentJourneyAndIndependentBankVerification(){String token=link("ENERGY");assertThatThrownBy(()->open(token,"MEDIA")).hasMessageContaining("another ADESA");String session=open(token,"ENERGY");var answers=VendorDemoFixtures.sample(0,"ENERGY");answers.remove("dataProtectionConsent");assertThatThrownBy(()->service.submit(session,"ENERGY",answers)).hasMessageContaining("Privacy Notice");answers.put("dataProtectionConsent",true);var receipt=service.submit(session,"ENERGY",answers);assertThat(receipt.get("status")).isEqualTo("PENDING_REVIEW");UUID id=UUID.fromString(String.valueOf(admin.applications().getFirst().get("id")));assertThat(((Map<?,?>)admin.profile(id,1).get("answers")).get("dataProtectionConsent")).isEqualTo(true);assertThat(((Map<?,?>)admin.profile(id,1).get("answers")).containsKey("signatureId")).isFalse();assertThat(admin.profile(id,1).get("eligibleForPayment")).isEqualTo(false);admin.status(id,"APPROVED","");assertThat(admin.profile(id,1).get("eligibleForPayment")).isEqualTo(false);admin.banking(id,"VERIFIED","Independent fictional bank check TX-DEMO");assertThat(admin.profile(id,1).get("eligibleForPayment")).isEqualTo(true);assertThat(admin.pdf(id,1)).startsWith("%PDF".getBytes(StandardCharsets.US_ASCII));assertThat(service.submit(session,"ENERGY",Map.of()).get("reference")).isEqualTo(receipt.get("reference"));}
 @Test void revokedLinksAndForeignDocumentsAreRejected(){String first=link("MEDIA"),second=link("MEDIA");String a=open(first,"MEDIA"),b=open(second,"MEDIA");byte[] image=VendorFiles.signature("Fictional Vendor","CLASSIC");assertThatThrownBy(()->service.uploadStart(a,"MEDIA",Map.of("category","SIGNATURE"))).hasMessageContaining("document category");UUID file=(UUID)service.uploadStart(a,"MEDIA",Map.of("filename","profile.png","category","Company profile","size",image.length,"mime","image/png")).get("id");assertThatThrownBy(()->service.chunk(b,"MEDIA",file,Map.of("index",0,"data",Base64.getEncoder().encodeToString(image)))).hasMessageContaining("not found");UUID linkId=(UUID)admin.links().stream().filter(l->String.valueOf(l.get("url")).endsWith(first)).findFirst().orElseThrow().get("id");admin.linkState(linkId,"REVOKED");assertThatThrownBy(()->open(first,"MEDIA")).hasMessageContaining("revoked");assertThatThrownBy(()->service.state(a,"MEDIA")).hasMessageContaining("revoked");}
 @Test void correctionAppendsImmutableRevisionAndResetsBankVerification(){String session=open(link("ENERGY"),"ENERGY");service.submit(session,"ENERGY",VendorDemoFixtures.sample(0,"ENERGY"));UUID id=(UUID)admin.applications().getFirst().get("id");admin.banking(id,"VERIFIED","Independent fictional check");String correction=String.valueOf(admin.request(id,"Update your fictional account and confirm again",7).get("url")).split("#request=")[1];String newSession=String.valueOf(service.open(correction,"ENERGY",true).get("session"));var changed=VendorDemoFixtures.sample(0,"ENERGY");changed.put("accountNumber","1111111111");service.submit(newSession,"ENERGY",changed);assertThat(admin.profile(id,0).get("current_revision")).isEqualTo(2);assertThat(admin.profile(id,0).get("banking_status")).isEqualTo("UNVERIFIED");assertThat(((Map<?,?>)admin.profile(id,1).get("answers")).get("accountNumber")).isEqualTo("0000000000");assertThatThrownBy(()->service.open(correction,"ENERGY",true)).hasMessageContaining("already completed");}
 @Test void unlistedEmployeeCannotReadMetadataFilesOrPdfsAndDefaultConnectionScopeIsEmpty(){service.submit(open(link("MEDIA"),"MEDIA"),"MEDIA",VendorDemoFixtures.sample(0,"MEDIA"));assertThat(db.queryForObject("select count(*) from vendor_private.application",Integer.class)).isZero();assertThat(db.queryForObject("select count(*) from vendor_private.document",Integer.class)).isZero();signIn(EmployeeRole.EMPLOYEE);assertThatThrownBy(admin::applications).hasMessageContaining("Vendor Management access");assertThatThrownBy(admin::links).hasMessageContaining("Vendor Management access");assertThatThrownBy(()->admin.pdf(UUID.randomUUID(),1)).hasMessageContaining("Vendor Management access");assertThatThrownBy(()->admin.documentTicket(UUID.randomUUID())).hasMessageContaining("Vendor Management access");}
}
