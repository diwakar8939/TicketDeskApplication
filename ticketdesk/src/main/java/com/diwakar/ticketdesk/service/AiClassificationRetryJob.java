package com.diwakar.ticketdesk.service;

import com.diwakar.ticketdesk.entity.AiClassification;
import com.diwakar.ticketdesk.entity.ClassificationStatus;
import com.diwakar.ticketdesk.repository.AiClassificationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

// Runs on a timer. Picks up classifications that FAILED or got stuck as PENDING
// (for example because the app restarted) and tries them again, up to a maximum number of runs.
// Note: this assumes ONE copy of the app is running. With two copies, both would pick the same rows.
@Component
public class AiClassificationRetryJob {

    private static final Logger log = LoggerFactory.getLogger(AiClassificationRetryJob.class);

    private final AiClassificationRepository classificationRepository;
    private final AiClassificationService classificationService;
    private final int maxRuns;
    private final long waitMinutes;

    public AiClassificationRetryJob(AiClassificationRepository classificationRepository,
                                    AiClassificationService classificationService,
                                    @Value("${app.ai.retry.max-runs:5}") int maxRuns,
                                    @Value("${app.ai.retry.wait-minutes:2}") long waitMinutes) {
        this.classificationRepository = classificationRepository;
        this.classificationService = classificationService;
        this.maxRuns = maxRuns;
        this.waitMinutes = waitMinutes;
    }

    @Scheduled(fixedDelayString = "${app.ai.retry.interval-ms:60000}",
            initialDelayString = "${app.ai.retry.initial-delay-ms:60000}")
    public void retryUnfinished() {
        // Only rows that have been quiet for a while. A row being worked on right now has a fresh updatedAt.
        LocalDateTime quietSince = LocalDateTime.now().minusMinutes(waitMinutes);

        List<AiClassification> unfinished = new ArrayList<>();
        unfinished.addAll(classificationRepository
                .findByStatusAndAttemptsLessThanAndUpdatedAtBefore(ClassificationStatus.FAILED, maxRuns, quietSince));
        unfinished.addAll(classificationRepository
                .findByStatusAndAttemptsLessThanAndUpdatedAtBefore(ClassificationStatus.PENDING, maxRuns, quietSince));

        if (unfinished.isEmpty()) {
            return;
        }

        log.info("Retrying {} unfinished AI classification(s)", unfinished.size());
        for (AiClassification classification : unfinished) {
            try {
                classificationService.processAsync(classification.getId());
            } catch (TaskRejectedException e) {
                log.warn("The AI waiting line is full. The rest will wait for the next run.");
                break;
            }
        }
    }
}
