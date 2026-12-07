package com.adesa.attendance.enterprise;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@Service @Transactional
public class NotificationCentre {
 private final JdbcTemplate db;
 public NotificationCentre(JdbcTemplate db){this.db=db;}
 private void scope(UUID user){if(db.queryForObject("select count(*) from public.employees where id=? and is_active",Integer.class,user)==0)throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Active account required");db.queryForObject("select set_config('enterprise.recipient',?,true)",String.class,user.toString());}
 public void publish(UUID recipient,String type,String title,String message,String priority,String module,UUID record,String destination,String event){
  if(!destination.startsWith("/")||destination.startsWith("//")||destination.contains("\\"))throw new IllegalArgumentException("Invalid notification destination");
  scope(recipient);db.queryForObject("select set_config('enterprise.publisher','true',true)",String.class);
  db.update("insert into enterprise_private.notification(recipient_id,type,title,message,priority,module,record_id,destination,event_key) values(?,?,?,?,?,?,?,?,?) on conflict(recipient_id,event_key) do nothing",recipient,type,title,message,priority,module,record,destination,event);
 }
 public Map<String,Object> inbox(UUID user,String search,String category,boolean unread,int page){scope(user);if(page<0||page>100000||search.length()>150||category.length()>40)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid notification filter");
  String authorisation=" and (module<>'ALERT' or exists(select from public.employees e where e.id=recipient_id and e.role='ADMIN' and e.is_active)) and (module<>'RECRUITMENT' or exists(select 1 from public.employees e join enterprise_private.candidate c on c.id=record_id join enterprise_private.vacancy v on v.id=c.vacancy_id where e.id=recipient_id and e.is_active and (e.role='ADMIN' or exists(select 1 from enterprise_private.recruitment_access a where a.employee_id=e.id and a.subsidiary=v.subsidiary))))";
  String where="recipient_id=? and (?='' or title ilike ? or message ilike ?) and (?='' or type=?) and (not ? or read_at is null)"+authorisation;
  Object[] args={user,search,"%"+search+"%","%"+search+"%",category,category,unread};
  var parameters=new ArrayList<>(Arrays.asList(args));parameters.add(page*25);
  return Map.of("items",db.queryForList("select * from enterprise_private.notification where "+where+" order by created_at desc,id desc limit 25 offset ?",parameters.toArray()),"total",db.queryForObject("select count(*) from enterprise_private.notification where "+where,Long.class,args),"unread",db.queryForObject("select count(*) from enterprise_private.notification where recipient_id=? and read_at is null"+authorisation,Long.class,user),"page",page);
 }
 public void read(UUID user,UUID id){scope(user);db.update("update enterprise_private.notification set read_at=coalesce(read_at,now()),delivery_status='READ' where recipient_id=? and (?::uuid is null or id=?)",user,id,id);}
 public Map<String,Object> preferences(UUID user){scope(user);db.update("insert into enterprise_private.notification_preferences(employee_id) values(?) on conflict do nothing",user);return db.queryForMap("select employee_id,sound,volume,desktop,email,mute_nonessential,array_to_json(disabled_categories)::text as disabled_categories from enterprise_private.notification_preferences where employee_id=?",user);}
 public void preferences(UUID user,Map<String,Object> input){scope(user);double volume=input.get("volume") instanceof Number n?n.doubleValue():-1;if(!Double.isFinite(volume)||volume<0||volume>1)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Volume must be between 0 and 1");
  Object raw=input.get("disabled_categories");if(!(raw instanceof List<?> categories)||categories.size()>12||categories.stream().anyMatch(c->!Set.of("GENERAL","RECRUITMENT","APPROVAL","ALERT","PAYMENT","CONTRACT","ATTENDANCE","ASSET").contains(c)))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Choose valid notification categories");
  preferences(user);String array="{"+String.join(",",categories.stream().map(Object::toString).toList())+"}";
  db.update("update enterprise_private.notification_preferences set sound=?,volume=?,desktop=?,email=?,mute_nonessential=?,disabled_categories=?::text[] where employee_id=?",Boolean.TRUE.equals(input.get("sound")),volume,Boolean.TRUE.equals(input.get("desktop")),Boolean.TRUE.equals(input.get("email")),Boolean.TRUE.equals(input.get("mute_nonessential")),array,user);
 }
}
