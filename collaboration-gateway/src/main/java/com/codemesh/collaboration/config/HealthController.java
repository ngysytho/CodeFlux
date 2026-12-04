package com.codemesh.collaboration.config;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Scheduler;
@RestController
public class HealthController {
    private final JdbcTemplate jdbc;private final Scheduler dbScheduler;
    public HealthController(JdbcTemplate jdbc,Scheduler dbScheduler){this.jdbc=jdbc;this.dbScheduler=dbScheduler;}
    @GetMapping("/health") public Mono<Map<String,String>> health(){return Mono.fromCallable(()->{jdbc.queryForObject("SELECT 1",Integer.class);return Map.of("status","UP");}).subscribeOn(dbScheduler);}
}
