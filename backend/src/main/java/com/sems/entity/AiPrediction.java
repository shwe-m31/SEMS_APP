package com.sems.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "ai_predictions")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AiPrediction {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "branch_id", nullable = false)
    private Branch branch;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PredictionType predictionType;

    private String itemName;

    private BigDecimal currentValue;

    private BigDecimal predictedValue;

    @Column(nullable = false)
    private LocalDate predictionDate;

    private BigDecimal confidenceLevel;

    @Column(columnDefinition = "TEXT")
    private String recommendation;

    @Column(name = "model_id")
    private Long modelId;

    @Column(name = "model_version")
    private Integer modelVersion;

    @Column(name = "prediction_method", length = 64)
    private String predictionMethod;

    @Column(name = "forecast_horizon_days")
    private Integer forecastHorizonDays;

    @Column(name = "actual_value")
    private BigDecimal actualValue;

    @Column(name = "evaluation_status", length = 32)
    private String evaluationStatus;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    public enum PredictionType {
        INVENTORY_DEMAND, SALES_TREND, PRODUCTIVITY, ML_SALES_FORECAST
    }
}
