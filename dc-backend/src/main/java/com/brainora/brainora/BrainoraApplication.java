package com.brainora.brainora;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.TimeZone;
import java.util.concurrent.Executor;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

@SpringBootApplication
@EnableScheduling
@EnableAsync
public class BrainoraApplication {

	public static void main(String[] args) {
		TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
		loadDotEnvIfPresent();
		SpringApplication.run(BrainoraApplication.class, args);
	}

	@Bean(name = "notificationTaskExecutor")
	public Executor notificationTaskExecutor() {
		ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
		executor.setCorePoolSize(4);
		executor.setMaxPoolSize(10);
		executor.setQueueCapacity(200);
		executor.setThreadNamePrefix("notify-exec-");
		executor.initialize();
		return executor;
	}

	private static void loadDotEnvIfPresent() {
		List<Path> candidates = List.of(
				Paths.get(".env"),
				Paths.get("dc-backend", ".env")
		);
		for (Path path : candidates) {
			if (!Files.isRegularFile(path)) continue;
			try {
				for (String rawLine : Files.readAllLines(path, StandardCharsets.UTF_8)) {
					String line = rawLine.trim();
					if (line.isEmpty() || line.startsWith("#")) continue;
					int eq = line.indexOf('=');
					if (eq <= 0) continue;
					String key = line.substring(0, eq).trim();
					String value = line.substring(eq + 1).trim();
					if (value.isEmpty()
							|| value.contains("ep-xxxx")
							|| "YOUR_PASSWORD".equals(value)
							|| key.startsWith("spring.datasource.")) {
						continue;
					}
					if (System.getenv(key) == null && System.getProperty(key) == null) {
						System.setProperty(key, value);
					}
				}
			} catch (IOException ignored) {
			}
			break;
		}
	}
}
