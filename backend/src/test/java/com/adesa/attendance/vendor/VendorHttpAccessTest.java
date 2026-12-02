package com.adesa.attendance.vendor;

import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.context.annotation.*;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.mock.web.MockServletContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import com.adesa.attendance.security.*;
import com.adesa.attendance.config.*;
import com.adesa.attendance.employee.EmployeeRepository;
import com.adesa.attendance.employee.EmployeeRole;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import com.fasterxml.jackson.databind.ObjectMapper;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Actual application security chain and method guards, without a database/server socket. */
class VendorHttpAccessTest {
 static final UUID DELEGATED = UUID.fromString("00000000-0000-0000-0000-000000000011");
 static AnnotationConfigWebApplicationContext context;static MockMvc http;
 @BeforeAll static void setup(){context=new AnnotationConfigWebApplicationContext();context.setServletContext(new MockServletContext());context.register(TestConfig.class);context.refresh();http=MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();}
 @AfterAll static void close(){context.close();}
 @Test void unlistedStaffCannotReadApplicationsDocumentsOrPdfs()throws Exception{
  for(String role:List.of("EMPLOYEE","IT_ADMIN","COO","FINANCE","PROCUREMENT"))for(String route:List.of("overview","links","notices","mail-preview","applications/00000000-0000-0000-0000-000000000001","applications/00000000-0000-0000-0000-000000000001/pdf","documents/download/stolen-ticket"))http.perform(get("/api/v1/vendor/admin/"+route).with(user("staff").roles(role,"CAMPAIGN_MANAGE"))).andExpect(status().isForbidden());
 }
 @Test void anonymousRequestsAreUnauthorised()throws Exception{http.perform(get("/api/v1/vendor/admin/overview")).andExpect(status().isUnauthorized());}
 @Test void administratorCanReadButMutationStillRequiresCsrf()throws Exception{
  http.perform(get("/api/v1/vendor/admin/overview").with(authentication(staff(UUID.randomUUID(),EmployeeRole.ADMIN)))).andExpect(status().isOk());
  http.perform(post("/api/v1/vendor/admin/links").with(authentication(staff(UUID.randomUUID(),EmployeeRole.ADMIN))).contentType("application/json").content("{}")).andExpect(status().isForbidden());
  http.perform(post("/api/v1/vendor/admin/links").with(authentication(staff(UUID.randomUUID(),EmployeeRole.ADMIN))).with(csrf()).contentType("application/json").content("{}")).andExpect(status().isOk());
 }
 @Test void hrAndListedEmployeesCanManageVendorsWithoutOtherAdminAccess()throws Exception{
  for(var actor:List.of(staff(UUID.randomUUID(),EmployeeRole.HR),staff(DELEGATED,EmployeeRole.EMPLOYEE))){
   http.perform(get("/api/v1/vendor/admin/overview").with(authentication(actor))).andExpect(status().isOk());
   http.perform(post("/api/v1/vendor/admin/links").with(authentication(actor)).with(csrf()).contentType("application/json").content("{}")).andExpect(status().isOk());
   http.perform(post("/api/v1/vendor/admin/links").with(authentication(actor)).contentType("application/json").content("{}")).andExpect(status().isForbidden());
   http.perform(get("/api/v1/admin/devices").with(authentication(actor))).andExpect(status().isForbidden());
  }
  http.perform(get("/api/v1/vendor/admin/overview").with(authentication(staff(UUID.randomUUID(),EmployeeRole.EMPLOYEE)))).andExpect(status().isForbidden());
 }
 private static UsernamePasswordAuthenticationToken staff(UUID employeeId, EmployeeRole role) {
  return UsernamePasswordAuthenticationToken.authenticated(
      new AuthenticatedEmployee(employeeId,"staff@example.test","Test Staff",role),null,
      List.of(new SimpleGrantedAuthority("ROLE_"+role.name())));
 }
 @Configuration @EnableWebMvc @Import({SecurityConfig.class,VendorAdminController.class,ApiAuthenticationEntryPoint.class,ApiAccessDeniedHandler.class,SecurityErrorWriter.class})
 static class TestConfig {
  @Bean VendorManagementAccess vendorManagementAccess(){return new VendorManagementAccess(DELEGATED.toString());}
  @Bean VendorAdmin admin(){var admin=mock(VendorAdmin.class);when(admin.overview()).thenReturn(Map.of("demo",true));when(admin.createLink(anyMap())).thenReturn(Map.of("id",UUID.randomUUID()));return admin;}
  @Bean EmployeeRepository employees(){return mock(EmployeeRepository.class);}
  @Bean AuthProperties authProperties(){return new AuthProperties();}
  @Bean AccountProperties accountProperties(){return new AccountProperties();}
  @Bean ObjectMapper objectMapper(){return new ObjectMapper().findAndRegisterModules();}
 }
}
