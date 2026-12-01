package com.workspace.backend;

import java.util.Map;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class HealthController {
	private static final String UP = "UP";

	@GetMapping("/health")
	Map<String, String> health() {
		return Map.of("status", UP);
	}

	@GetMapping(value = "/api/health", produces = MediaType.APPLICATION_JSON_VALUE)
	HealthResponse apiHealth() {
		return new HealthResponse(UP, "enterprise-ai-workspace");
	}
}
