package com.adesa.attendance.enterprise;
import org.springframework.boot.*;import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;import org.springframework.stereotype.Component;import org.springframework.jdbc.core.JdbcTemplate;import org.springframework.core.annotation.Order;import org.springframework.core.Ordered;
@Component @Order(Ordered.HIGHEST_PRECEDENCE) @ConditionalOnProperty(name="enterprise.enabled",havingValue="true")
public class EnterpriseDatabaseGuard implements ApplicationRunner {
 private final JdbcTemplate db;public EnterpriseDatabaseGuard(JdbcTemplate db){this.db=db;}
 public void run(ApplicationArguments args){if(Boolean.TRUE.equals(db.queryForObject("select rolsuper or rolbypassrls from pg_roles where rolname=current_user",Boolean.class)))throw new IllegalStateException("Enterprise notifications require a non-superuser database account without BYPASSRLS");Boolean secure=db.queryForObject("select count(*)=2 and bool_and(relrowsecurity and relforcerowsecurity) from pg_class c join pg_namespace n on n.oid=c.relnamespace where n.nspname='enterprise_private' and c.relname in ('notification','notification_preferences')",Boolean.class);if(!Boolean.TRUE.equals(secure))throw new IllegalStateException("Enterprise notification row security is not installed");}
}
