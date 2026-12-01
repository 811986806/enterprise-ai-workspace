package com.workspace.backend;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class BackendApplication {

	public static void main(String[] args) {
		// 用启动参数初始化 Spring 应用。
		SpringApplication.run(BackendApplication.class, args);
	}

}
