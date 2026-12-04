-- ============================================================================
-- SEMS migration v3 - multi-tenant operational extensions
--
-- Backward compatible: only adds tables / nullable columns / indexes and never
-- drops or rewrites existing business data. Hibernate `ddl-auto=update` creates
-- the same structures automatically; run this script when you manage the schema
-- manually (production style) or when you want the indexes applied up front.
--
-- Safe to run more than once: every change is guarded by information_schema.
-- ============================================================================

USE sems_db;

DROP PROCEDURE IF EXISTS sems_add_column;
DELIMITER $$
CREATE PROCEDURE sems_add_column(IN tbl VARCHAR(64), IN col VARCHAR(64), IN defn TEXT)
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = tbl AND COLUMN_NAME = col
    ) THEN
        SET @ddl = CONCAT('ALTER TABLE `', tbl, '` ADD COLUMN `', col, '` ', defn);
        PREPARE stmt FROM @ddl;
        EXECUTE stmt;
        DEALLOCATE PREPARE stmt;
    END IF;
END$$
DELIMITER ;

DROP PROCEDURE IF EXISTS sems_add_index;
DELIMITER $$
CREATE PROCEDURE sems_add_index(IN tbl VARCHAR(64), IN idx VARCHAR(64), IN cols VARCHAR(255))
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = tbl AND INDEX_NAME = idx
    ) THEN
        SET @ddl = CONCAT('ALTER TABLE `', tbl, '` ADD INDEX `', idx, '` (', cols, ')');
        PREPARE stmt FROM @ddl;
        EXECUTE stmt;
        DEALLOCATE PREPARE stmt;
    END IF;
END$$
DELIMITER ;

-- ---------------------------------------------------------------------------
-- Task workflow: progress, timestamps and completion notes
-- ---------------------------------------------------------------------------
CALL sems_add_column('tasks', 'progress', 'INT DEFAULT 0');
CALL sems_add_column('tasks', 'started_at', 'DATETIME NULL');
CALL sems_add_column('tasks', 'completed_at', 'DATETIME NULL');
CALL sems_add_column('tasks', 'completion_notes', 'TEXT NULL');

-- ---------------------------------------------------------------------------
-- Inventory: max level, supplier link, purchase price, batch and expiry
-- ---------------------------------------------------------------------------
CALL sems_add_column('inventory', 'maximum_stock_level', 'DECIMAL(12,2) NULL');
CALL sems_add_column('inventory', 'expiry_date', 'DATE NULL');
CALL sems_add_column('inventory', 'batch_number', 'VARCHAR(80) NULL');
CALL sems_add_column('inventory', 'supplier_id', 'BIGINT NULL');
CALL sems_add_column('inventory', 'price', 'DECIMAL(12,2) DEFAULT 0');
CALL sems_add_column('inventory', 'purchase_price', 'DECIMAL(12,2) DEFAULT 0');
CALL sems_add_column('inventory', 'sku', 'VARCHAR(80) NULL');

-- ---------------------------------------------------------------------------
-- Products: retail identifiers, variants and electronics warranty data
-- ---------------------------------------------------------------------------
CALL sems_add_column('products', 'sku', 'VARCHAR(80) NULL');
CALL sems_add_column('products', 'barcode', 'VARCHAR(80) NULL');
CALL sems_add_column('products', 'brand', 'VARCHAR(120) NULL');
CALL sems_add_column('products', 'size', 'VARCHAR(40) NULL');
CALL sems_add_column('products', 'color', 'VARCHAR(40) NULL');
CALL sems_add_column('products', 'warranty_months', 'INT NULL');
CALL sems_add_column('products', 'serial_tracked', 'BOOLEAN DEFAULT FALSE');

-- ---------------------------------------------------------------------------
-- Suppliers (organization scoped, never shared across tenants)
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS suppliers (
    id BIGINT NOT NULL AUTO_INCREMENT,
    organization_id BIGINT NOT NULL,
    name VARCHAR(180) NOT NULL,
    contact_person VARCHAR(120) NULL,
    phone VARCHAR(40) NULL,
    email VARCHAR(180) NULL,
    address TEXT NULL,
    category VARCHAR(80) NULL,
    payment_terms VARCHAR(80) NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at DATETIME(6) NULL,
    PRIMARY KEY (id),
    KEY idx_supplier_org (organization_id),
    CONSTRAINT fk_supplier_organization FOREIGN KEY (organization_id) REFERENCES organizations (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- ---------------------------------------------------------------------------
-- Task status history (audit trail for every workflow transition)
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS task_status_history (
    id BIGINT NOT NULL AUTO_INCREMENT,
    task_id BIGINT NOT NULL,
    from_status VARCHAR(30) NULL,
    to_status VARCHAR(30) NOT NULL,
    changed_by BIGINT NULL,
    note TEXT NULL,
    created_at DATETIME(6) NULL,
    PRIMARY KEY (id),
    KEY idx_task_history_task (task_id),
    CONSTRAINT fk_task_history_task FOREIGN KEY (task_id) REFERENCES tasks (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- ---------------------------------------------------------------------------
-- Reporting / isolation indexes
-- ---------------------------------------------------------------------------
CALL sems_add_index('bills', 'idx_bill_branch_created', '`branch_id`, `created_at`');
CALL sems_add_index('sales', 'idx_sale_branch_created', '`branch_id`, `sale_date`');
CALL sems_add_index('expenses', 'idx_expense_branch_date', '`branch_id`, `expense_date`');
CALL sems_add_index('attendance', 'idx_attendance_worker_date', '`worker_id`, `date`');
CALL sems_add_index('inventory', 'idx_inventory_branch', '`branch_id`');
CALL sems_add_index('inventory_transactions', 'idx_invtxn_branch_created', '`branch_id`, `created_at`');
CALL sems_add_index('tasks', 'idx_task_branch_status', '`branch_id`, `status`');
CALL sems_add_index('tasks', 'idx_task_assigned', '`assigned_to_id`');
CALL sems_add_index('notifications', 'idx_notification_user_created', '`user_id`, `created_at`');
CALL sems_add_index('worker_shifts', 'idx_worker_shift_date', '`worker_id`, `date`');

DROP PROCEDURE IF EXISTS sems_add_column;
DROP PROCEDURE IF EXISTS sems_add_index;

-- Verification hints:
--   SELECT COUNT(*) FROM suppliers;
--   SELECT status, COUNT(*) FROM tasks GROUP BY status;
--   SELECT SUM(total_amount) FROM bills WHERE created_at >= CURDATE() - INTERVAL 30 DAY;
