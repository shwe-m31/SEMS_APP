package com.sems.ml;

import com.sems.entity.Sales;
import com.sems.repository.SalesRepository;
import org.springframework.stereotype.Service;
import org.tribuo.Example;
import org.tribuo.Feature;
import org.tribuo.impl.ArrayExample;
import org.tribuo.regression.Regressor;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Extracts historical daily sales for a branch and builds leak-free feature vectors
 * for Tribuo Random Forest Regression.
 */
@Service
public class SalesFeatureService {

    public static final String FEATURE_SCHEMA_VERSION = "sales-daily-v1";
    public static final String TARGET_NAME = "daily_sales_revenue";

    public static final String F_PREV_1D = "prev_1d_revenue";
    public static final String F_PREV_7D_AVG = "prev_7d_avg_revenue";
    public static final String F_PREV_14D_AVG = "prev_14d_avg_revenue";
    public static final String F_PREV_30D_AVG = "prev_30d_avg_revenue";
    public static final String F_SAME_WEEKDAY_7D = "same_weekday_last_week_revenue";
    public static final String F_SAME_WEEKDAY_4W_AVG = "same_weekday_4w_avg_revenue";
    public static final String F_PREV_7D_STDDEV = "prev_7d_stddev_revenue";
    public static final String F_DAY_OF_WEEK = "day_of_week";
    public static final String F_DAY_OF_MONTH = "day_of_month";
    public static final String F_MONTH = "month";
    public static final String F_IS_WEEKEND = "is_weekend";

    private final SalesRepository salesRepository;
    private final SalesForecastProperties properties;

    public SalesFeatureService(SalesRepository salesRepository, SalesForecastProperties properties) {
        this.salesRepository = salesRepository;
        this.properties = properties;
    }

    public record DailyFeatureRow(
            LocalDate date,
            double targetRevenue,
            double prev1dRevenue,
            double prev7dAvgRevenue,
            double prev14dAvgRevenue,
            double prev30dAvgRevenue,
            double sameWeekdayLastWeekRevenue,
            double sameWeekday4wAvgRevenue,
            double prev7dStddevRevenue,
            int dayOfWeek,
            int dayOfMonth,
            int month,
            double isWeekend
    ) {
        public Example<Regressor> toTribuoExample() {
            List<Feature> features = List.of(
                    new Feature(F_PREV_1D, prev1dRevenue),
                    new Feature(F_PREV_7D_AVG, prev7dAvgRevenue),
                    new Feature(F_PREV_14D_AVG, prev14dAvgRevenue),
                    new Feature(F_PREV_30D_AVG, prev30dAvgRevenue),
                    new Feature(F_SAME_WEEKDAY_7D, sameWeekdayLastWeekRevenue),
                    new Feature(F_SAME_WEEKDAY_4W_AVG, sameWeekday4wAvgRevenue),
                    new Feature(F_PREV_7D_STDDEV, prev7dStddevRevenue),
                    new Feature(F_DAY_OF_WEEK, dayOfWeek),
                    new Feature(F_DAY_OF_MONTH, dayOfMonth),
                    new Feature(F_MONTH, month),
                    new Feature(F_IS_WEEKEND, isWeekend)
            );
            return new ArrayExample<>(new Regressor(TARGET_NAME, targetRevenue), features);
        }

        public Example<Regressor> toPredictionExample() {
            List<Feature> features = List.of(
                    new Feature(F_PREV_1D, prev1dRevenue),
                    new Feature(F_PREV_7D_AVG, prev7dAvgRevenue),
                    new Feature(F_PREV_14D_AVG, prev14dAvgRevenue),
                    new Feature(F_PREV_30D_AVG, prev30dAvgRevenue),
                    new Feature(F_SAME_WEEKDAY_7D, sameWeekdayLastWeekRevenue),
                    new Feature(F_SAME_WEEKDAY_4W_AVG, sameWeekday4wAvgRevenue),
                    new Feature(F_PREV_7D_STDDEV, prev7dStddevRevenue),
                    new Feature(F_DAY_OF_WEEK, dayOfWeek),
                    new Feature(F_DAY_OF_MONTH, dayOfMonth),
                    new Feature(F_MONTH, month),
                    new Feature(F_IS_WEEKEND, isWeekend)
            );
            return new ArrayExample<>(new Regressor(TARGET_NAME, Double.NaN), features);
        }
    }

    public record PreparedSalesDataset(
            boolean eligible,
            String reason,
            LocalDate historyStartDate,
            LocalDate historyEndDate,
            int totalOperationalDays,
            int nonZeroSalesDays,
            Map<LocalDate, Double> dailyRevenueSeries,
            List<DailyFeatureRow> featureRows
    ) {}

    /**
     * Aggregates historical sales for a single branch up to {@code endDateInclusive},
     * zero-filling operational days between the first recorded sale and {@code endDateInclusive},
     * and validates training eligibility.
     */
    public PreparedSalesDataset prepareDatasetForBranch(Long branchId, LocalDate endDateInclusive) {
        List<Sales> rawSales = salesRepository.findByBranchId(branchId);
        return prepareFromSalesRecords(rawSales, endDateInclusive);
    }

    public PreparedSalesDataset prepareFromSalesRecords(List<Sales> rawSales, LocalDate endDateInclusive) {
        if (rawSales == null || rawSales.isEmpty()) {
            return new PreparedSalesDataset(
                    false,
                    "No historical sales records exist for this branch.",
                    null, null, 0, 0, Map.of(), List.of()
            );
        }

        Map<LocalDate, BigDecimal> aggregated = new TreeMap<>();
        for (Sales sale : rawSales) {
            if (sale == null || sale.getSaleDate() == null || sale.getAmount() == null) {
                continue;
            }
            LocalDate saleDate = sale.getSaleDate();
            if (saleDate.isAfter(endDateInclusive)) {
                continue;
            }
            aggregated.merge(saleDate, sale.getAmount(), BigDecimal::add);
        }

        if (aggregated.isEmpty()) {
            return new PreparedSalesDataset(
                    false,
                    "No completed historical sales records exist on or before " + endDateInclusive + ".",
                    null, null, 0, 0, Map.of(), List.of()
            );
        }

        LocalDate firstSaleDate = aggregated.keySet().iterator().next();
        long totalDaysLong = ChronoUnit.DAYS.between(firstSaleDate, endDateInclusive) + 1;
        int totalDays = (int) Math.max(0, totalDaysLong);

        Map<LocalDate, Double> dailySeries = new LinkedHashMap<>();
        int nonZeroDays = 0;
        for (LocalDate d = firstSaleDate; !d.isAfter(endDateInclusive); d = d.plusDays(1)) {
            BigDecimal val = aggregated.getOrDefault(d, BigDecimal.ZERO);
            double doubleVal = Math.max(0.0, val.doubleValue());
            if (doubleVal > 0.0) {
                nonZeroDays++;
            }
            dailySeries.put(d, doubleVal);
        }

        SalesForecastProperties.SalesForecast policy = properties.getSalesForecast();
        if (totalDays < policy.getMinHistoryDays()) {
            return new PreparedSalesDataset(
                    false,
                    String.format("Insufficient history: %d operational days available, minimum %d days required.",
                            totalDays, policy.getMinHistoryDays()),
                    firstSaleDate, endDateInclusive, totalDays, nonZeroDays, dailySeries, List.of()
            );
        }

        if (nonZeroDays < policy.getMinNonZeroSalesDays()) {
            return new PreparedSalesDataset(
                    false,
                    String.format("Insufficient active trading days: %d days with sales recorded, minimum %d required.",
                            nonZeroDays, policy.getMinNonZeroSalesDays()),
                    firstSaleDate, endDateInclusive, totalDays, nonZeroDays, dailySeries, List.of()
            );
        }

        int warmup = policy.getWarmupDays();
        List<DailyFeatureRow> rows = new ArrayList<>();
        LocalDate featureStart = firstSaleDate.plusDays(warmup);
        for (LocalDate targetDate = featureStart; !targetDate.isAfter(endDateInclusive); targetDate = targetDate.plusDays(1)) {
            double target = dailySeries.getOrDefault(targetDate, 0.0);
            rows.add(buildFeatureRow(targetDate, target, dailySeries));
        }

        int minRequiredRows = policy.getMinTrainingSamples() + policy.getMinValidationSamples();
        if (rows.size() < minRequiredRows) {
            return new PreparedSalesDataset(
                    false,
                    String.format("Insufficient feature rows after %d-day lookback warmup: %d available, minimum %d required.",
                            warmup, rows.size(), minRequiredRows),
                    firstSaleDate, endDateInclusive, totalDays, nonZeroDays, dailySeries, rows
            );
        }

        return new PreparedSalesDataset(
                true,
                "Eligible for training.",
                firstSaleDate, endDateInclusive, totalDays, nonZeroDays, dailySeries, rows
        );
    }

    /**
     * Builds a single leak-free feature row for {@code targetDate} using only
     * observations strictly prior to {@code targetDate} in {@code dailySeries}.
     */
    public DailyFeatureRow buildFeatureRow(LocalDate targetDate, double targetRevenue, Map<LocalDate, Double> dailySeries) {
        double prev1d = dailySeries.getOrDefault(targetDate.minusDays(1), 0.0);
        double prev7dAvg = rollingAverage(dailySeries, targetDate, 7);
        double prev14dAvg = rollingAverage(dailySeries, targetDate, 14);
        double prev30dAvg = rollingAverage(dailySeries, targetDate, 30);
        double sameWeekday7d = dailySeries.getOrDefault(targetDate.minusDays(7), prev7dAvg);
        double sameWeekday4wAvg = sameWeekdayAverage(dailySeries, targetDate, 4);
        double prev7dStddev = rollingStdDev(dailySeries, targetDate, 7, prev7dAvg);

        DayOfWeek dow = targetDate.getDayOfWeek();
        double isWeekend = (dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY) ? 1.0 : 0.0;

        return new DailyFeatureRow(
                targetDate,
                targetRevenue,
                prev1d,
                prev7dAvg,
                prev14dAvg,
                prev30dAvg,
                sameWeekday7d,
                sameWeekday4wAvg,
                prev7dStddev,
                dow.getValue(),
                targetDate.getDayOfMonth(),
                targetDate.getMonthValue(),
                isWeekend
        );
    }

    private double rollingAverage(Map<LocalDate, Double> series, LocalDate targetDate, int windowDays) {
        double sum = 0.0;
        for (int i = 1; i <= windowDays; i++) {
            sum += series.getOrDefault(targetDate.minusDays(i), 0.0);
        }
        return sum / windowDays;
    }

    private double sameWeekdayAverage(Map<LocalDate, Double> series, LocalDate targetDate, int weeks) {
        double sum = 0.0;
        int count = 0;
        for (int w = 1; w <= weeks; w++) {
            LocalDate d = targetDate.minusWeeks(w);
            if (series.containsKey(d)) {
                sum += series.get(d);
                count++;
            }
        }
        return count > 0 ? sum / count : rollingAverage(series, targetDate, 7);
    }

    private double rollingStdDev(Map<LocalDate, Double> series, LocalDate targetDate, int windowDays, double mean) {
        double sqDiff = 0.0;
        for (int i = 1; i <= windowDays; i++) {
            double val = series.getOrDefault(targetDate.minusDays(i), 0.0);
            double diff = val - mean;
            sqDiff += diff * diff;
        }
        return Math.sqrt(sqDiff / windowDays);
    }
}
