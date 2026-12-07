package com.sems.ml;

import com.sems.entity.Branch;
import com.sems.repository.BranchRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Scheduled weekly retraining for branch-level Tribuo sales forecasting models.
 * Runs asynchronously on a configurable cron schedule; never triggered by dashboard page loads.
 */
@Component
public class SalesTrainingScheduler {

    private static final Logger log = LoggerFactory.getLogger(SalesTrainingScheduler.class);

    private final BranchRepository branchRepository;
    private final SalesTrainingService trainingService;
    private final SalesForecastProperties properties;

    public SalesTrainingScheduler(BranchRepository branchRepository,
                                  SalesTrainingService trainingService,
                                  SalesForecastProperties properties) {
        this.branchRepository = branchRepository;
        this.trainingService = trainingService;
        this.properties = properties;
    }

    @Scheduled(cron = "${sems.ml.sales-forecast.cron:0 0 2 * * SUN}")
    public void scheduledRetraining() {
        if (!properties.getSalesForecast().isSchedulingEnabled()) {
            return;
        }
        log.info("Starting scheduled weekly Tribuo sales forecast retraining...");
        List<Branch> branches = branchRepository.findAll();
        int promoted = 0;
        int rejected = 0;
        int skipped = 0;
        int failed = 0;

        for (Branch branch : branches) {
            if (branch.getOrganization() == null) {
                continue;
            }
            try {
                SalesTrainingService.TrainingResult result = trainingService.trainBranchInternal(
                        branch.getOrganization().getId(), branch.getId(), branch.getName());
                switch (result.status()) {
                    case "APPROVED" -> promoted++;
                    case "REJECTED" -> rejected++;
                    case "INSUFFICIENT_DATA", "TRAINING_IN_PROGRESS" -> skipped++;
                    default -> failed++;
                }
            } catch (Exception ex) {
                failed++;
                log.error("Scheduled ML training failed for branch {}: {}", branch.getId(), ex.getMessage(), ex);
            }
        }
        log.info("Scheduled Tribuo retraining complete: promoted={}, rejected={}, skipped={}, failed={}",
                promoted, rejected, skipped, failed);
    }
}
