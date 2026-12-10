package com.communitypulse.comparison;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/reports")
class ReportController {

    private final ReportOrchestrationService orchestration;

    ReportController(ReportOrchestrationService orchestration) {
        this.orchestration = orchestration;
    }

    @PostMapping
    ReportComparison generate(@RequestBody(required = false) GenerateReportRequest request) {
        Integer windowDays = request == null ? null : request.windowDays();
        boolean demo = request != null && Boolean.TRUE.equals(request.demo());
        try {
            return orchestration.generate(windowDays, demo);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage(), e);
        }
    }

    @GetMapping("/latest")
    ResponseEntity<ReportComparison> latest() {
        return orchestration.latest().map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/demo")
    ReportComparison demo(@RequestParam(required = false) Integer windowDays) {
        try {
            return orchestration.generate(windowDays, true);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage(), e);
        }
    }

    record GenerateReportRequest(Integer windowDays, Boolean demo) {
    }
}
