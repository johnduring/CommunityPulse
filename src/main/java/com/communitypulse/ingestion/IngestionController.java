package com.communitypulse.ingestion;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/ingestion")
class IngestionController {

    private final IngestionService service;

    IngestionController(IngestionService service) {
        this.service = service;
    }

    @PostMapping("/run")
    ResponseEntity<IngestionRun> run() {
        return ResponseEntity.accepted().body(service.startAsync());
    }

    @GetMapping("/runs/latest")
    ResponseEntity<IngestionRun> latest() {
        return service.latestRun().map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.notFound().build());
    }
}
