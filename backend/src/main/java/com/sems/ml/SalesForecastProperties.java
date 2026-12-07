package com.sems.ml;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "sems.ml")
@Data
public class SalesForecastProperties {

    private String storageDir = "storage/ml-models";
    private SalesForecast salesForecast = new SalesForecast();

    @Data
    public static class SalesForecast {
        private int minHistoryDays = 45;
        private int warmupDays = 30;
        private int minTrainingSamples = 10;
        private int minValidationSamples = 5;
        private int minNonZeroSalesDays = 10;
        private double validationRatio = 0.20;
        private int numTrees = 50;
        private int maxDepth = 8;
        private float minChildWeight = 2.0f;
        private float featureSubsampleFraction = 0.7f;
        private long seed = 42L;
        private String cron = "0 0 2 * * SUN";
        private boolean schedulingEnabled = true;
    }
}
