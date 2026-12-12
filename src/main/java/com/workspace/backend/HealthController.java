package com.workspace.backend;

import java.util.Map;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 本控制类为售后工作台提供应用存活检查。旧路径继续返回状态，新路径额外返回应用名称，便于调试时确认浏览器经开发代理连到的是正确后端。
 * 两个接口仅返回本地构造的轻量响应，不调用模型、不查询数据库，也不读取客户资料或密钥。即便未启用模型，健康检查仍然可用。
 * 健康检查通过代表应用可访问，不能据此判断模型供应商或业务链路是否可用。
 */
@RestController
class HealthController {
	// 初始化存活接口共用的就绪状态。
	private static final String UP = "UP";

	@GetMapping("/health")
	Map<String, String> health() {
		return Map.of("status", UP);
	}

	@GetMapping(value = "/api/health", produces = MediaType.APPLICATION_JSON_VALUE)
	HealthResponse apiHealth() {
		// 用运行状态和应用名创建健康响应。
		return new HealthResponse(UP, "enterprise-ai-workspace");
	}
}
