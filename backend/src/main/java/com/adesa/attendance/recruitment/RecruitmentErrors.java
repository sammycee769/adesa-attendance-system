package com.adesa.attendance.recruitment;
import java.util.Map;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.*;

@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes=RecruitmentController.class)
public class RecruitmentErrors {
 @ExceptionHandler(org.springframework.web.server.ResponseStatusException.class) public ResponseEntity<?> expected(org.springframework.web.server.ResponseStatusException e){return ResponseEntity.status(e.getStatusCode()).body(Map.of("message",e.getReason()==null?"Recruitment request failed":e.getReason()));}
 @ExceptionHandler(org.springframework.dao.DataAccessException.class) public ResponseEntity<?> database(){return ResponseEntity.status(503).body(Map.of("message","Recruitment is temporarily unavailable. Please try again."));}
}
