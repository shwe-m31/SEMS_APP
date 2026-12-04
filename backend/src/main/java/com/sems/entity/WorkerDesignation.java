package com.sems.entity;

public enum WorkerDesignation {
    // Shop designations
    SALES_ASSISTANT("Sales Assistant"),
    SALES_EXECUTIVE("Sales Executive"),
    STORE_ASSISTANT("Store Assistant"),
    STOCK_ASSISTANT("Stock Assistant"),
    INVENTORY_ASSISTANT("Inventory Assistant"),
    CUSTOMER_SERVICE_ASSISTANT("Customer Service Assistant"),
    GENERAL_SHOP_WORKER("General Shop Worker"),

    // Shared / Universal designations
    CASHIER("Cashier"),
    DELIVERY_WORKER("Delivery Worker"),

    // Restaurant designations
    CHEF("Chef"),
    KITCHEN_ASSISTANT("Kitchen Assistant"),
    WAITER("Waiter"),
    INVENTORY_WORKER("Inventory Worker"),
    CLEANING_WORKER("Cleaning Worker");

    private final String label;

    WorkerDesignation(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    public boolean isShopDesignation() {
        return this == SALES_ASSISTANT || this == SALES_EXECUTIVE || this == STORE_ASSISTANT
                || this == STOCK_ASSISTANT || this == INVENTORY_ASSISTANT || this == CASHIER
                || this == DELIVERY_WORKER || this == CUSTOMER_SERVICE_ASSISTANT || this == GENERAL_SHOP_WORKER;
    }

    public boolean isRestaurantDesignation() {
        return this == CHEF || this == KITCHEN_ASSISTANT || this == WAITER
                || this == CASHIER || this == INVENTORY_WORKER || this == DELIVERY_WORKER
                || this == CLEANING_WORKER;
    }

    public static WorkerDesignation fromString(String text) {
        if (text == null || text.trim().isEmpty()) {
            return null;
        }
        String normalized = text.trim().toUpperCase().replace(" ", "_");
        for (WorkerDesignation d : WorkerDesignation.values()) {
            if (d.name().equalsIgnoreCase(normalized) || d.label.equalsIgnoreCase(text.trim())) {
                return d;
            }
        }
        return null;
    }
}
