package com.diwakar.ticketdesk.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.SyncTaskExecutor;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;

// Turns on @Async and @Scheduled, and defines the thread pool used for AI work.
@Configuration
@EnableAsync
@EnableScheduling
public class AsyncConfig {

    // The normal setup: a small pool of background threads with a limited waiting line.
    //   2 threads always ready, up to 4 when busy, 50 jobs may wait in line.
    //   If the line is full, new jobs are REJECTED (we handle that: the retry job picks them up later).
    @Bean(name = "aiTaskExecutor")
    @ConditionalOnProperty(name = "app.ai.async", havingValue = "true", matchIfMissing = true)
    public ThreadPoolTaskExecutor aiTaskExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(50);
        executor.setThreadNamePrefix("ai-");
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(15);
        return executor;
    }

    // app.ai.async=false: run the work on the SAME thread, one after another.
    // Used by most tests (so results are predictable) and handy when debugging.
    @Bean(name = "aiTaskExecutor")
    @ConditionalOnProperty(name = "app.ai.async", havingValue = "false")
    public Executor aiSameThreadExecutor() {
        return new SyncTaskExecutor();
    }
}
