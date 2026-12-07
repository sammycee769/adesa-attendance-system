package com.adesa.attendance.enterprise;

import java.util.*;
import java.util.concurrent.*;
import com.adesa.attendance.security.AuthenticatedEmployee;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.springframework.http.MediaType;

@RestController @RequestMapping("/api/v1/notifications")
@ConditionalOnProperty(name="enterprise.enabled",havingValue="true")
public class NotificationController {
 private final NotificationCentre service;
 private final ConcurrentHashMap<UUID,Connection> connections=new ConcurrentHashMap<>();
 private record Connection(UUID user,jakarta.servlet.http.HttpSession session,SseEmitter emitter){}
 public NotificationController(NotificationCentre service){this.service=service;}
 private UUID user(Authentication auth){return AuthenticatedEmployee.from(auth).employeeId();}
 @GetMapping public Map<String,Object> list(Authentication auth,@RequestParam(defaultValue="")String search,@RequestParam(defaultValue="")String category,@RequestParam(defaultValue="false")boolean unread,@RequestParam(defaultValue="0")int page){return service.inbox(user(auth),search,category,unread,page);}
 @PostMapping("/read-all") public void all(Authentication auth){service.read(user(auth),null);}
 @PostMapping("/{id}/read") public void read(Authentication auth,@PathVariable UUID id){service.read(user(auth),id);}
 @GetMapping("/preferences") public Map<String,Object> preferences(Authentication auth){return service.preferences(user(auth));}
 @PutMapping("/preferences") public void preferences(Authentication auth,@RequestBody Map<String,Object> input){service.preferences(user(auth),input);}
 @GetMapping(value="/stream",produces=MediaType.TEXT_EVENT_STREAM_VALUE) public SseEmitter stream(Authentication auth,HttpServletRequest request){
  UUID id=UUID.randomUUID(),employee=user(auth);var emitter=new SseEmitter(25000L);
  var connection=new Connection(employee,request.getSession(false),emitter);synchronized(connections){if(connections.size()>=1000||connections.values().stream().filter(c->c.user().equals(employee)).count()>=4)throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.TOO_MANY_REQUESTS,"Too many notification streams; polling remains available");connections.put(id,connection);}
  emitter.onCompletion(()->connections.remove(id));emitter.onTimeout(()->{connections.remove(id);emitter.complete();});emitter.onError(e->connections.remove(id));
  send(id,connection);return emitter;
 }
 @jakarta.annotation.PreDestroy public void close(){connections.values().forEach(c->c.emitter().complete());connections.clear();}
 @Scheduled(fixedDelay=5000) public void updates(){connections.forEach(this::send);}
 private void send(UUID id,Connection connection){try{
  if(connection.session()==null||connection.session().getAttribute("SPRING_SECURITY_CONTEXT")==null){connections.remove(id);connection.emitter().complete();return;}
  connection.emitter().send(SseEmitter.event().name("inbox").reconnectTime(3000).data(service.inbox(connection.user(),"","",false,0)));
 }catch(Exception ignored){connections.remove(id);connection.emitter().complete();}}
}
