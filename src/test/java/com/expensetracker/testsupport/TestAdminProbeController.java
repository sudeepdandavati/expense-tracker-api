package com.expensetracker.testsupport;

import java.util.Map;

import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin")
@Profile("test")
public class TestAdminProbeController {

	@GetMapping("/probe")
	public Map<String, String> probe() {
		return Map.of("status", "admin");
	}

}