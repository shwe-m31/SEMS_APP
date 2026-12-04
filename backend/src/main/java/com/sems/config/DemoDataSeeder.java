package com.sems.config;

import com.sems.entity.*;
import com.sems.repository.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.*;

/**
 * Deterministic demonstration data for seven retail businesses.
 *
 * Design rules:
 *  - never deletes or resets anything; existing organizations are reused by name
 *  - if an organization already has bills, its history is left untouched
 *  - all randomness is seeded per business, so repeated runs on a fresh database
 *    produce identical data
 *  - sales line amounts are scaled so their sum equals the bill total; stock
 *    movements are derived back from sales so quantities reconcile exactly
 */
@Component
public class DemoDataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);
    private static final String DEMO_PASSWORD = "Demo@123";
    private static final int HISTORY_DAYS = 90;

    private final UserRepository userRepository;
    private final OrganizationRepository organizationRepository;
    private final BranchRepository branchRepository;
    private final AdminRepository adminRepository;
    private final WorkerRepository workerRepository;
    private final SupplierRepository supplierRepository;
    private final ProductRepository productRepository;
    private final InventoryRepository inventoryRepository;
    private final InventoryTransactionRepository transactionRepository;
    private final ShiftRepository shiftRepository;
    private final WorkerShiftRepository workerShiftRepository;
    private final AttendanceRepository attendanceRepository;
    private final TaskRepository taskRepository;
    private final BillRepository billRepository;
    private final SalesRepository salesRepository;
    private final ExpenseRepository expenseRepository;
    private final LogisticsRepository logisticsRepository;
    private final NotificationRepository notificationRepository;
    private final RecipeItemRepository recipeItemRepository;
    private final PasswordEncoder passwordEncoder;
    private final TransactionTemplate transactionTemplate;

    @Value("${sems.demo.seed:true}")
    private boolean enabled;

    public DemoDataSeeder(UserRepository userRepository,
                          OrganizationRepository organizationRepository,
                          BranchRepository branchRepository,
                          AdminRepository adminRepository,
                          WorkerRepository workerRepository,
                          SupplierRepository supplierRepository,
                          ProductRepository productRepository,
                          InventoryRepository inventoryRepository,
                          InventoryTransactionRepository transactionRepository,
                          ShiftRepository shiftRepository,
                          WorkerShiftRepository workerShiftRepository,
                          AttendanceRepository attendanceRepository,
                          TaskRepository taskRepository,
                          BillRepository billRepository,
                          SalesRepository salesRepository,
                          ExpenseRepository expenseRepository,
                          LogisticsRepository logisticsRepository,
                          NotificationRepository notificationRepository,
                          RecipeItemRepository recipeItemRepository,
                          PasswordEncoder passwordEncoder,
                          org.springframework.transaction.PlatformTransactionManager transactionManager) {
        this.userRepository = userRepository;
        this.organizationRepository = organizationRepository;
        this.branchRepository = branchRepository;
        this.adminRepository = adminRepository;
        this.workerRepository = workerRepository;
        this.supplierRepository = supplierRepository;
        this.productRepository = productRepository;
        this.inventoryRepository = inventoryRepository;
        this.transactionRepository = transactionRepository;
        this.shiftRepository = shiftRepository;
        this.workerShiftRepository = workerShiftRepository;
        this.attendanceRepository = attendanceRepository;
        this.taskRepository = taskRepository;
        this.billRepository = billRepository;
        this.salesRepository = salesRepository;
        this.expenseRepository = expenseRepository;
        this.logisticsRepository = logisticsRepository;
        this.notificationRepository = notificationRepository;
        this.recipeItemRepository = recipeItemRepository;
        this.passwordEncoder = passwordEncoder;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    // ------------------------------------------------------------- data model

    private record Item(String name, String category, BigDecimal price, BigDecimal cost,
                        String unit, int minimum, boolean perishable, String size, String color) {
    }

    private record Biz(String name, String category, String subCategory, Organization.IndustryType industry,
                       String city, String state, String slug, String prefix, int taxRate,
                       List<Item> products, List<Item> materials, List<String> suppliers,
                       List<String> taskTitles, List<String> expenseNotes) {
    }

    private record SaleLine(Inventory inventory, BigDecimal quantity, BigDecimal amount,
                            LocalDateTime at, String billNumber) {
    }

    private static Item prod(String name, String category, double price, double cost, String unit, int min,
                             boolean perishable) {
        return new Item(name, category, BigDecimal.valueOf(price), BigDecimal.valueOf(cost), unit, min,
                perishable, null, null);
    }

    private static Item variant(String name, String category, double price, double cost, int min,
                                String size, String color) {
        return new Item(name, category, BigDecimal.valueOf(price), BigDecimal.valueOf(cost), "pcs", min,
                false, size, color);
    }

    private static Item mat(String name, double cost, String unit, int min, boolean perishable) {
        return new Item(name, "RAW_MATERIAL", BigDecimal.valueOf(cost), BigDecimal.valueOf(cost), unit, min,
                perishable, null, null);
    }

    private static List<Biz> businesses() {
        List<Biz> all = new ArrayList<>();

        all.add(new Biz("Hello World Bakery", "SHOPS", "Bakery Shop", Organization.IndustryType.FOOD_RETAIL,
                "Chennai", "Tamil Nadu", "helloworldbakery", "HWB", 5,
                List.of(
                        prod("White Bread", "Breads", 45, 28, "pcs", 15, true),
                        prod("Wheat Bread", "Breads", 55, 35, "pcs", 15, true),
                        prod("Chocolate Cake", "Cakes", 550, 320, "pcs", 4, true),
                        prod("Black Forest Cake", "Cakes", 650, 380, "pcs", 3, true),
                        prod("Red Velvet Cake", "Cakes", 700, 420, "pcs", 3, true),
                        prod("Croissant", "Pastries", 45, 25, "pcs", 12, true),
                        prod("Chocolate Muffin", "Pastries", 40, 22, "pcs", 12, true),
                        prod("Cookies", "Biscuits", 120, 70, "pack", 10, true),
                        prod("Donut", "Pastries", 35, 20, "pcs", 15, true),
                        prod("Puff", "Savouries", 30, 18, "pcs", 20, true),
                        prod("Sandwich", "Savouries", 80, 50, "pcs", 10, true),
                        prod("Cupcake", "Cakes", 50, 30, "pcs", 10, true)),
                List.of(
                        mat("Wheat Flour", 45, "kg", 40, true),
                        mat("Maida", 42, "kg", 30, true),
                        mat("Sugar", 45, "kg", 20, true),
                        mat("Butter", 520, "kg", 8, true),
                        mat("Milk", 60, "L", 15, true),
                        mat("Eggs", 7, "pcs", 60, true),
                        mat("Yeast", 400, "kg", 2, true),
                        mat("Cocoa Powder", 350, "kg", 4, true),
                        mat("Chocolate", 600, "kg", 4, true),
                        mat("Baking Powder", 250, "kg", 2, true),
                        mat("Cream", 220, "L", 5, true),
                        mat("Vanilla Essence", 1800, "L", 1, true)),
                List.of("Anna Nagar Flour Mills", "Madras Dairy", "Kalyani Sugars", "Cocoa House",
                        "Sri Balaji Eggs", "Chennai Packaging Co"),
                List.of("Prepare morning bread batch", "Prepare 20 chocolate cakes", "Check oven temperature",
                        "Inspect ingredient quality", "Package customer orders", "Clean production equipment",
                        "Update expired product records", "Prepare custom cake order", "Restock display counter"),
                List.of("Daily flour purchase", "Butter and cream replenishment", "Electricity bill",
                        "Production staff salary", "Cake box packaging", "Oven maintenance")));

        all.add(new Biz("Spice Garden", "RESTAURANTS", "Restaurant", Organization.IndustryType.FOOD_RETAIL,
                "Coimbatore", "Tamil Nadu", "spicegarden", "SG", 5,
                List.of(
                        prod("Chicken Biryani", "Biryani", 280, 140, "plate", 10, true),
                        prod("Veg Biryani", "Biryani", 220, 100, "plate", 10, true),
                        prod("Paneer Butter Masala", "Curries", 260, 130, "plate", 8, true),
                        prod("Butter Naan", "Breads", 45, 18, "pcs", 20, true),
                        prod("Masala Dosa", "South Indian", 90, 40, "plate", 12, true),
                        prod("Fried Rice", "Rice", 160, 70, "plate", 12, true),
                        prod("Chicken 65", "Starters", 240, 120, "plate", 8, true),
                        prod("Meals", "South Indian", 150, 70, "plate", 15, true),
                        prod("Fresh Lime Juice", "Beverages", 60, 20, "glass", 15, false),
                        prod("Tea", "Beverages", 25, 8, "cup", 30, false),
                        prod("Coffee", "Beverages", 40, 12, "cup", 30, false)),
                List.of(
                        mat("Rice", 55, "kg", 40, true),
                        mat("Chicken", 220, "kg", 15, true),
                        mat("Vegetables", 40, "kg", 25, true),
                        mat("Onion", 35, "kg", 20, true),
                        mat("Tomato", 40, "kg", 20, true),
                        mat("Cooking Oil", 140, "L", 12, true),
                        mat("Spices", 500, "kg", 4, true),
                        mat("Paneer", 320, "kg", 6, true),
                        mat("Milk", 60, "L", 15, true),
                        mat("Flour", 45, "kg", 20, true),
                        mat("Eggs", 7, "pcs", 60, true)),
                List.of("Kovai Rice Traders", "Fresh Chicken Supply", "Uzhavar Vegetable Market",
                        "Spice Bazaar", "Aavin Dairy", "Coimbatore Gas Supply"),
                List.of("Prepare lunch prep batch", "Check biryani masala stock", "Clean kitchen exhaust",
                        "Receive vegetable delivery", "Update menu availability", "Train new kitchen helper",
                        "Audit food wastage register", "Inspect dining area before opening",
                        "Prepare takeaway packaging"),
                List.of("Vegetable purchase", "Chicken procurement", "LPG cylinder refill",
                        "Kitchen staff salary", "Dining maintenance", "Takeaway packaging")));

        all.add(new Biz("FreshMart", "STORES", "Supermarket", Organization.IndustryType.FOOD_RETAIL,
                "Bengaluru", "Karnataka", "freshmart", "FM", 12,
                List.of(
                        prod("Rice", "Staples", 65, 52, "kg", 40, false),
                        prod("Wheat Flour", "Staples", 48, 38, "kg", 35, false),
                        prod("Cooking Oil", "Staples", 165, 140, "L", 25, false),
                        prod("Milk", "Dairy", 58, 50, "L", 30, true),
                        prod("Bread", "Bakery", 45, 34, "pcs", 20, true),
                        prod("Biscuits", "Snacks", 35, 26, "pcs", 40, false),
                        prod("Detergent", "Home Care", 210, 165, "pcs", 20, false),
                        prod("Soap", "Personal Care", 45, 33, "pcs", 30, false),
                        prod("Shampoo", "Personal Care", 320, 250, "pcs", 15, false),
                        prod("Soft Drinks", "Beverages", 40, 30, "pcs", 40, false),
                        prod("Snacks", "Snacks", 25, 18, "pcs", 50, false),
                        prod("Tomatoes", "Vegetables", 38, 28, "kg", 20, true),
                        prod("Apples", "Fruits", 160, 125, "kg", 15, true)),
                List.of(
                        new Item("Carry Bags", "SUPPLY", BigDecimal.valueOf(2), BigDecimal.valueOf(2), "pcs", 100,
                                false, null, null),
                        new Item("Price Labels", "SUPPLY", BigDecimal.valueOf(1), BigDecimal.valueOf(1), "pcs", 200,
                                false, null, null),
                        new Item("Billing Rolls", "SUPPLY", BigDecimal.valueOf(45), BigDecimal.valueOf(45), "roll", 20,
                                false, null, null)),
                List.of("Karnataka Staples Depot", "Nandini Dairy", "FMCG Distributors",
                        "Fresh Farm Produce", "Home Care Wholesale", "Snack World"),
                List.of("Restock beverage aisle", "Check expiry dates on dairy", "Update shelf price tags",
                        "Receive morning shipment", "Clean checkout counters", "Audit fast-moving SKUs",
                        "Reorder low stock items", "Manage weekend promotions"),
                List.of("Bulk staples purchase", "Dairy replenishment", "Electricity bill",
                        "Store staff salary", "Shopping bag purchase", "Refrigeration maintenance")));

        all.add(new Biz("Urban Threads", "SHOPS", "Clothing Shop", Organization.IndustryType.TEXTILE_FABRIC,
                "Chennai", "Tamil Nadu", "urbanthreads", "UT", 12,
                List.of(
                        variant("Men's Shirts", "Formal Wear", 899, 520, 6, "M", "White"),
                        variant("Men's Shirts", "Formal Wear", 949, 540, 6, "L", "Blue"),
                        variant("Women's Kurtis", "Ethnic Wear", 1299, 750, 5, "M", "Green"),
                        variant("Women's Kurtis", "Ethnic Wear", 1349, 780, 5, "L", "Maroon"),
                        variant("Jeans", "Denim", 1899, 1100, 6, "32", "Blue"),
                        variant("T-Shirts", "Casual Wear", 599, 320, 8, "M", "Black"),
                        variant("Sarees", "Ethnic Wear", 3499, 2100, 4, "Free", "Silk Red"),
                        variant("Dresses", "Western Wear", 1599, 900, 5, "M", "Floral"),
                        variant("Jackets", "Outerwear", 2299, 1400, 4, "L", "Navy"),
                        variant("Formal Wear", "Formal Wear", 2799, 1700, 4, "40", "Grey")),
                List.of(
                        mat("Cotton Fabric", 380, "m", 40, false),
                        mat("Silk Fabric", 1200, "m", 15, false),
                        mat("Denim Fabric", 450, "m", 30, false),
                        mat("Thread", 80, "pcs", 25, false),
                        mat("Buttons", 5, "pcs", 200, false),
                        mat("Zippers", 25, "pcs", 50, false),
                        mat("Dye", 350, "kg", 4, false),
                        mat("Packaging Covers", 8, "pcs", 100, false)),
                List.of("Erode Cotton Mills", "Surat Silk House", "Tirupur Knit Suppliers",
                        "Chennai Trims", "Fabric Dye Works", "Retail Packaging Co"),
                List.of("Arrange new arrivals display", "Update size-wise stock", "Handle customer returns",
                        "Steam iron formal wear", "Tag price labels for sarees", "Verify fabric delivery",
                        "Prepare festive window display"),
                List.of("Fabric purchase", "Store rent", "Sales staff salary", "Tailoring charges",
                        "Packaging covers", "Store lighting maintenance")));

        all.add(new Biz("Brew & Bean", "RESTAURANTS", "Café", Organization.IndustryType.FOOD_RETAIL,
                "Hyderabad", "Telangana", "brewandbean", "BB", 5,
                List.of(
                        prod("Cappuccino", "Coffee", 160, 45, "cup", 15, true),
                        prod("Espresso", "Coffee", 120, 30, "cup", 15, true),
                        prod("Latte", "Coffee", 180, 55, "cup", 15, true),
                        prod("Cold Coffee", "Coffee", 200, 70, "glass", 12, true),
                        prod("Sandwiches", "Food", 140, 70, "pcs", 10, true),
                        prod("Brownies", "Bakery", 120, 50, "pcs", 8, true),
                        prod("Croissants", "Bakery", 90, 40, "pcs", 10, true),
                        prod("Tea", "Beverages", 50, 10, "cup", 20, true),
                        prod("Milkshakes", "Beverages", 190, 75, "glass", 10, true)),
                List.of(
                        mat("Coffee Beans", 1200, "kg", 4, false),
                        mat("Milk", 60, "L", 20, true),
                        mat("Sugar", 45, "kg", 8, false),
                        mat("Chocolate Syrup", 350, "L", 4, false),
                        mat("Ice", 20, "kg", 10, true),
                        mat("Bread", 45, "pcs", 12, true),
                        mat("Butter", 520, "kg", 4, true),
                        mat("Cheese", 480, "kg", 4, true)),
                List.of("Chikmagalur Coffee Roasters", "Heritage Dairy", "Bakery Ingredients Hub",
                        "Packaging Studio", "Fresh Bread Supply"),
                List.of("Calibrate espresso grinder", "Prepare cold brew batch", "Check milk temperature log",
                        "Restock pastry counter", "Clean steam wands", "Update peak-hour menu board",
                        "Train barista on latte art"),
                List.of("Coffee bean purchase", "Milk and dairy", "Cafe rent", "Barista salary",
                        "Takeaway cups", "Espresso machine service")));

        all.add(new Biz("City Electronics", "SHOPS", "Electronics Shop", Organization.IndustryType.OTHER_MSME,
                "Mumbai", "Maharashtra", "cityelectronics", "CE", 18,
                List.of(
                        prod("Smartphones", "Mobiles", 18999, 15500, "pcs", 3, false),
                        prod("Laptops", "Computers", 64999, 56000, "pcs", 2, false),
                        prod("Headphones", "Audio", 2499, 1600, "pcs", 6, false),
                        prod("Keyboards", "Accessories", 1499, 900, "pcs", 8, false),
                        prod("Mice", "Accessories", 799, 450, "pcs", 10, false),
                        prod("Monitors", "Displays", 12999, 10500, "pcs", 3, false),
                        prod("Chargers", "Accessories", 999, 550, "pcs", 12, false),
                        prod("Power Banks", "Accessories", 1899, 1200, "pcs", 8, false),
                        prod("Smart Watches", "Wearables", 4999, 3500, "pcs", 5, false)),
                List.of(
                        new Item("Packaging Boxes", "SUPPLY", BigDecimal.valueOf(30), BigDecimal.valueOf(30), "pcs", 50,
                                false, null, null),
                        new Item("Anti-static Bags", "SUPPLY", BigDecimal.valueOf(12), BigDecimal.valueOf(12), "pcs", 100,
                                false, null, null),
                        new Item("Warranty Cards", "SUPPLY", BigDecimal.valueOf(5), BigDecimal.valueOf(5), "pcs", 100,
                                false, null, null)),
                List.of("Metro Electronics Distributors", "Gadget World Wholesale", "Prime Accessories",
                        "Mumbai Packaging", "Smart Device Imports"),
                List.of("Update serial number register", "Test new smartphone stock", "Arrange monitor display",
                        "Process warranty return", "Reconcile charger stock", "Label accessories shelf",
                        "Verify laptop invoice"),
                List.of("Smartphone inventory purchase", "Showroom rent", "Sales staff salary",
                        "Courier and transport", "Packaging material", "Air conditioner service")));

        all.add(new Biz("Green Basket", "STORES", "Grocery Store", Organization.IndustryType.FOOD_RETAIL,
                "Pune", "Maharashtra", "greenbasket", "GB", 5,
                List.of(
                        prod("Rice", "Staples", 62, 50, "kg", 30, false),
                        prod("Pulses", "Staples", 120, 100, "kg", 25, false),
                        prod("Vegetables", "Fresh Produce", 45, 32, "kg", 20, true),
                        prod("Fruits", "Fresh Produce", 140, 110, "kg", 15, true),
                        prod("Dairy Products", "Dairy", 60, 48, "pcs", 25, true),
                        prod("Cooking Oil", "Staples", 160, 138, "L", 20, false),
                        prod("Spices", "Spices", 480, 400, "kg", 8, false),
                        prod("Packaged Foods", "Packaged", 85, 65, "pcs", 30, false),
                        prod("Household Essentials", "Household", 210, 165, "pcs", 15, false),
                        prod("Bread", "Bakery", 42, 32, "pcs", 15, true),
                        prod("Eggs", "Dairy", 7, 6, "pcs", 60, true)),
                List.of(
                        new Item("Carry Bags", "SUPPLY", BigDecimal.valueOf(2), BigDecimal.valueOf(2), "pcs", 100,
                                false, null, null),
                        new Item("Crates", "SUPPLY", BigDecimal.valueOf(350), BigDecimal.valueOf(350), "pcs", 6,
                                false, null, null)),
                List.of("Pune Grain Merchants", "Fresh Farm Collective", "Maharashtra Dairy",
                        "Spice Traders", "Eco Packaging", "Household Distributors"),
                List.of("Check produce freshness", "Rotate dairy stock", "Weigh and pack pulses",
                        "Update daily price board", "Record wastage", "Receive fruit delivery",
                        "Clean storage crates"),
                List.of("Vegetable purchase", "Grain purchase", "Store rent", "Shop assistant salary",
                        "Carry bag purchase", "Cold storage electricity")));

        return all;
    }

    private static final String[] ADMIN_NAMES = {
            "Priya Nair", "Arjun Menon", "Sneha Kulkarni", "Rahul Desai", "Meera Iyer",
            "Vikram Shetty", "Ananya Rao"
    };
    private static final String[] WORKER_NAMES = {
            "Ramesh Kumar", "Lakshmi Devi", "Suresh Babu", "Kavitha Rani", "Manoj Pillai", "Deepa Sharma",
            "Arun Prasad", "Nisha Verma", "Ganesh Patil", "Pooja Joshi", "Vijay Singh", "Anjali Mehta",
            "Kiran Reddy", "Swathi Nair", "Ajay Gupta", "Divya Menon", "Sathish Kumar", "Ritu Agarwal"
    };

    // ---------------------------------------------------------------- runner

    @Override
    public void run(ApplicationArguments args) {
        if (!enabled) {
            log.info("Demo seeding disabled (sems.demo.seed=false)");
            return;
        }
        int index = 0;
        for (Biz biz : businesses()) {
            try {
                final int seedIndex = index++;
                transactionTemplate.executeWithoutResult(status -> seedBusiness(biz, seedIndex));
            } catch (Exception ex) {
                log.error("Demo seeding failed for {}: {}", biz.name(), ex.getMessage(), ex);
            }
        }
    }

    private void seedBusiness(Biz biz, int index) {
        Organization organization = findOrganization(biz.name());
        if (organization != null) {
            boolean hasHistory = branchRepository.findByOrganizationId(organization.getId()).stream()
                    .anyMatch(branch -> billRepository.countByBranchId(branch.getId()) > 0);
            if (hasHistory) {
                log.info("Skipping {} - operational history already exists", biz.name());
                return;
            }
        }

        String hashedPassword = passwordEncoder.encode(DEMO_PASSWORD);
        Random random = new Random(4200L + index);
        LocalDate today = LocalDate.now();
        LocalDate start = today.minusDays(HISTORY_DAYS - 1L);

        if (organization == null) {
            User owner = findOrCreateUser("owner@" + biz.slug() + ".in", biz.slug() + ".owner",
                    ownerName(index), User.Role.OWNER, hashedPassword);
            organization = new Organization();
            organization.setOwner(owner);
            organization.setName(biz.name());
            organization.setType(Organization.OrganizationType.MEDIUM);
            organization.setIndustryType(biz.industry());
            organization.setCategory(biz.category());
            organization.setSubCategory(biz.subCategory());
            organization.setHasBranches(true);
            organization = organizationRepository.save(organization);
        }

        List<Branch> branches = branchRepository.findByOrganizationId(organization.getId());
        if (branches.isEmpty()) {
            branches = List.of(
                    createBranch(organization, biz, biz.name() + " - Main Branch", biz.city(), "MG Road", 1),
                    createBranch(organization, biz, biz.name() + " - City Branch", biz.city(), "Market Street", 2));
        }
        List<Branch> activeBranches = branches.stream().limit(2).toList();

        // ---- suppliers
        List<Supplier> suppliers = new ArrayList<>();
        for (int i = 0; i < biz.suppliers().size(); i++) {
            Supplier supplier = findOrCreateSupplier(organization, biz.suppliers().get(i), i);
            if (supplier != null) suppliers.add(supplier);
        }

        List<User> ownerAndAdmins = new ArrayList<>();
        if (organization.getOwner() != null) ownerAndAdmins.add(organization.getOwner());

        int totalWorkers = 0;
        for (int b = 0; b < activeBranches.size(); b++) {
            Branch branch = activeBranches.get(b);

            // ---- one admin per branch
            String adminEmail = "manager" + (b + 1) + "@" + biz.slug() + ".in";
            User adminUser = findOrCreateUser(adminEmail, biz.slug() + ".manager" + (b + 1),
                    ADMIN_NAMES[(index + b) % ADMIN_NAMES.length], User.Role.ADMIN, hashedPassword);
            adminUser.setMustChangePassword(false);
            userRepository.save(adminUser);
            Admin admin = adminRepository.findByUserId(adminUser.getId()).orElse(null);
            if (admin == null) {
                admin = new Admin();
                admin.setUser(adminUser);
                admin.setBranch(branch);
                admin.setDesignation("Branch Manager");
                adminRepository.save(admin);
            } else if (!Objects.equals(admin.getBranch().getId(), branch.getId())) {
                admin.setBranch(branch);
                adminRepository.save(admin);
            }
            ownerAndAdmins.add(adminUser);

            // ---- three workers per branch
            List<Worker> branchWorkers = new ArrayList<>();
            for (int w = 0; w < 3; w++) {
                int n = b * 3 + w + 1;
                String workerEmail = "worker" + n + "@" + biz.slug() + ".in";
                String name = WORKER_NAMES[(index * 3 + b * 3 + w) % WORKER_NAMES.length];
                User workerUser = findOrCreateUser(workerEmail, biz.slug() + ".worker" + n,
                        name, User.Role.WORKER, hashedPassword);
                workerUser.setMustChangePassword(false);
                userRepository.save(workerUser);
                Worker worker = workerRepository.findByUserId(workerUser.getId()).orElse(null);
                if (worker == null) {
                    worker = new Worker();
                    worker.setUser(workerUser);
                    worker.setBranch(branch);
                    worker.setEmployeeId(uniqueEmployeeId(biz.prefix() + "-" + (b + 1) + "-" + (w + 1)));
                    worker.setDesignation(designationFor(biz, w));
                    worker.setSalary(BigDecimal.valueOf(19000 + w * 3000 + b * 1000));
                    worker.setHireDate(today.minusMonths(8 + w));
                    worker.setStatus(Worker.WorkerStatus.ACTIVE);
                    worker = workerRepository.save(worker);
                }
                branchWorkers.add(worker);
                totalWorkers++;
            }

            // ---- shifts
            List<Shift> shifts = ensureShifts(branch);
            // ---- products and inventory
            List<Product> products = ensureProducts(branch, biz);
            List<Inventory> productInventory = ensureProductInventory(branch, biz, products, suppliers, random, today);
            List<Inventory> materialInventory = ensureMaterialInventory(branch, biz, suppliers, random, today);
            ensureRecipes(biz, products, materialInventory);

            if (billRepository.countByBranchId(branch.getId()) > 0) {
                log.info("Branch {} already has bills - history untouched", branch.getName());
                continue;
            }

            // ---- sales history
            List<SaleLine> saleLines = new ArrayList<>();
            long billSequence = 1;
            Map<Long, BigDecimal> soldByInventory = new HashMap<>();
            for (int d = 0; d < HISTORY_DAYS; d++) {
                LocalDate date = start.plusDays(d);
                boolean weekend = date.getDayOfWeek().getValue() >= 6;
                int billsToday = 2 + random.nextInt(weekend ? 3 : 2);
                for (int bIndex = 0; bIndex < billsToday; bIndex++) {
                    int hour = 9 + random.nextInt(12);
                    LocalDateTime at = date.atTime(hour, random.nextInt(60));
                    Bill bill = new Bill();
                    bill.setBranch(branch);
                    bill.setBillNumber(biz.prefix() + "-" + branch.getId() + "-" + date.toString().replace("-", "")
                            + "-" + String.format("%04d", billSequence++));
                    bill.setCustomerName(random.nextInt(4) == 0 ? customerName(random) : null);
                    bill.setPaymentMethod(random.nextInt(10) < 5 ? "CASH" : (random.nextBoolean() ? "UPI" : "CARD"));
                    bill.setCreatedBy(branchWorkers.get(random.nextInt(branchWorkers.size())).getUser().getId());
                    bill.setCreatedAt(at);
                    bill.setDiscount(BigDecimal.ZERO);
                    bill.setTax(BigDecimal.ZERO);

                    int lineCount = 1 + random.nextInt(3);
                    Set<Integer> chosen = new HashSet<>();
                    List<BillItem> items = new ArrayList<>();
                    BigDecimal subtotal = BigDecimal.ZERO;
                    for (int l = 0; l < lineCount; l++) {
                        int productIndex = biasedIndex(random, products.size());
                        if (!chosen.add(productIndex)) continue;
                        Product product = products.get(productIndex);
                        Inventory inventory = productInventory.get(productIndex);
                        BigDecimal quantity = product.getPrice().compareTo(BigDecimal.valueOf(2000)) > 0
                                ? BigDecimal.ONE
                                : BigDecimal.valueOf(1 + random.nextInt(weekend ? 4 : 3));
                        BigDecimal unitPrice = product.getPrice();
                        BigDecimal lineTotal = unitPrice.multiply(quantity).setScale(2, RoundingMode.HALF_UP);

                        BillItem item = new BillItem();
                        item.setBill(bill);
                        item.setProduct(product);
                        item.setInventoryId(inventory.getId());
                        item.setProductName(product.getName());
                        item.setQuantity(quantity);
                        item.setPrice(unitPrice);
                        item.setTotal(lineTotal);
                        items.add(item);
                        subtotal = subtotal.add(lineTotal);
                    }
                    if (items.isEmpty()) continue;

                    int discountRoll = random.nextInt(100);
                    BigDecimal discount = discountRoll < 6
                            ? subtotal.multiply(BigDecimal.valueOf(10)).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP)
                            : (discountRoll < 14
                                    ? subtotal.multiply(BigDecimal.valueOf(5)).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP)
                                    : BigDecimal.ZERO);
                    BigDecimal tax = subtotal.subtract(discount)
                            .multiply(BigDecimal.valueOf(biz.taxRate())).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
                    BigDecimal total = subtotal.subtract(discount).add(tax);

                    bill.setSubtotal(subtotal);
                    bill.setDiscount(discount);
                    bill.setTax(tax);
                    bill.setTotalAmount(total);
                    bill.setItems(items);
                    Bill savedBill = billRepository.save(bill);

                    // Sales line amounts add up exactly to the bill total.
                    BigDecimal factor = subtotal.signum() == 0 ? BigDecimal.ONE
                            : total.divide(subtotal, 8, RoundingMode.HALF_UP);
                    BigDecimal allocated = BigDecimal.ZERO;
                    for (int i = 0; i < items.size(); i++) {
                        BillItem item = items.get(i);
                        BigDecimal amount = i == items.size() - 1
                                ? total.subtract(allocated)
                                : item.getTotal().multiply(factor).setScale(2, RoundingMode.HALF_UP);
                        allocated = allocated.add(amount);

                        Sales sale = new Sales();
                        sale.setBranch(branch);
                        sale.setBill(savedBill);
                        sale.setProduct(item.getProduct());
                        sale.setProductName(item.getProductName());
                        sale.setQuantity(item.getQuantity());
                        sale.setAmount(amount);
                        sale.setSaleDate(date);
                        salesRepository.save(sale);

                        Inventory inventory = productInventory.get(products.indexOf(item.getProduct()));
                        saleLines.add(new SaleLine(inventory, item.getQuantity(), amount, at, savedBill.getBillNumber()));
                        soldByInventory.merge(inventory.getId(), item.getQuantity(), BigDecimal::add);
                    }
                }
            }

            // ---- reconcile stock with sales + wastage
            for (int i = 0; i < productInventory.size(); i++) {
                Inventory inventory = productInventory.get(i);
                BigDecimal sold = soldByInventory.getOrDefault(inventory.getId(), BigDecimal.ZERO);
                BigDecimal minimum = inventory.getMinimumStockLevel();
                BigDecimal targetFinal;
                int riskRoll = random.nextInt(100);
                if (riskRoll < 12) {
                    targetFinal = minimum.multiply(BigDecimal.valueOf(0.4)).setScale(0, RoundingMode.HALF_UP);
                } else if (riskRoll < 30) {
                    targetFinal = minimum.setScale(0, RoundingMode.HALF_UP);
                } else {
                    targetFinal = minimum.multiply(BigDecimal.valueOf(1.5 + random.nextDouble() * 2))
                            .setScale(0, RoundingMode.HALF_UP);
                }
                BigDecimal wastage = biz.products().get(i).perishable()
                        ? BigDecimal.valueOf(random.nextInt(3)) : BigDecimal.ZERO;
                BigDecimal opening = targetFinal.add(sold).add(wastage);

                inventory.setQuantity(opening);
                inventoryRepository.save(inventory);
                createTransaction(inventory, branch, InventoryTransaction.TransactionType.ADD, opening,
                        BigDecimal.ZERO, opening, "Opening stock - demo baseline", start.atStartOfDay());

                BigDecimal running = opening;
                List<SaleLine> lines = saleLines.stream()
                        .filter(line -> line.inventory().getId().equals(inventory.getId()))
                        .sorted(Comparator.comparing(SaleLine::at)).toList();
                for (SaleLine line : lines) {
                    BigDecimal previous = running;
                    running = running.subtract(line.quantity());
                    createTransaction(inventory, branch, InventoryTransaction.TransactionType.REMOVE,
                            line.quantity(), previous, running,
                            "Sale via bill " + line.billNumber(), line.at());
                }
                if (wastage.signum() > 0) {
                    BigDecimal previous = running;
                    running = running.subtract(wastage);
                    createTransaction(inventory, branch, InventoryTransaction.TransactionType.REMOVE,
                            wastage, previous, running, "Expired stock written off",
                            today.minusDays(random.nextInt(5)).atTime(20, 0));
                }
                inventory.setQuantity(running.max(BigDecimal.ZERO));
                inventory.setLastUpdated(LocalDateTime.now());
                inventoryRepository.save(inventory);
            }

            // ---- raw material consumption
            for (Inventory material : materialInventory) {
                BigDecimal minimum = material.getMinimumStockLevel();
                BigDecimal finalTarget = minimum.multiply(BigDecimal.valueOf(0.8 + random.nextDouble() * 2))
                        .setScale(1, RoundingMode.HALF_UP);
                BigDecimal consumed = minimum.multiply(BigDecimal.valueOf(1.2)).setScale(1, RoundingMode.HALF_UP);
                BigDecimal opening = finalTarget.add(consumed);
                material.setQuantity(opening);
                inventoryRepository.save(material);
                createTransaction(material, branch, InventoryTransaction.TransactionType.ADD, opening,
                        BigDecimal.ZERO, opening, "Opening stock - demo baseline", start.atStartOfDay());

                BigDecimal running = opening;
                for (int c = 0; c < 6; c++) {
                    BigDecimal usage = consumed.divide(BigDecimal.valueOf(6), 1, RoundingMode.HALF_UP);
                    if (c == 5) usage = consumed.subtract(consumed.divide(BigDecimal.valueOf(6), 1,
                            RoundingMode.HALF_UP).multiply(BigDecimal.valueOf(5)));
                    BigDecimal previous = running;
                    running = running.subtract(usage);
                    createTransaction(material, branch, InventoryTransaction.TransactionType.REMOVE,
                            usage, previous, running, "Production consumption",
                            start.plusDays(14L * c + 3).atTime(7, 30));
                }
                material.setQuantity(running.max(BigDecimal.ZERO));
                material.setLastUpdated(LocalDateTime.now());
                inventoryRepository.save(material);
            }

            // ---- attendance, shifts, tasks, expenses, logistics, notifications
            seedAttendance(branch, branchWorkers, shifts, random, today);
            seedTasks(branch, branchWorkers, admin, biz, random, today);
            seedExpenses(branch, biz, random, start, today);
            seedLogistics(branch, biz, suppliers, random, today);
        }

        seedNotifications(organization, activeBranches, ownerAndAdmins, totalWorkers, random, biz);
        log.info("Seeded demo business {} with {} branches and {} workers", biz.name(),
                activeBranches.size(), totalWorkers);
    }

    // ------------------------------------------------------------- master data

    private Organization findOrganization(String name) {
        return organizationRepository.findAll().stream()
                .filter(o -> o.getName() != null && o.getName().equalsIgnoreCase(name))
                .findFirst().orElse(null);
    }

    private String ownerName(int index) {
        return switch (index) {
            case 0 -> "Mohan Raj";
            case 1 -> "Sundar Krishnan";
            case 2 -> "Vikram Malhotra";
            case 3 -> "Anitha Selvam";
            case 4 -> "Rohit Sharma";
            case 5 -> "Naveen Gupta";
            default -> "Meena Pillai";
        };
    }

    private String customerName(Random random) {
        String[] names = {"Walk-in", "Ramesh", "Kavya", "Arjun", "Sneha", "Vikram", "Priya", "Karthik"};
        return names[random.nextInt(names.length)];
    }

    private int biasedIndex(Random random, int size) {
        return (int) Math.floor(Math.pow(random.nextDouble(), 1.35) * size) % size;
    }

    private User findOrCreateUser(String email, String username, String name, User.Role role, String hash) {
        return userRepository.findByEmail(email).orElseGet(() -> {
            User user = new User();
            user.setEmail(email);
            user.setUsername(uniqueUsername(username));
            user.setName(name);
            user.setPassword(hash);
            user.setRole(role);
            user.setPhone("+91-9" + String.format("%09d", Math.floorMod(email.hashCode(), 1_000_000_000)));
            user.setMustChangePassword(false);
            return userRepository.save(user);
        });
    }

    private String uniqueUsername(String base) {
        if (!userRepository.existsByUsername(base)) return base;
        int suffix = 2;
        while (userRepository.existsByUsername(base + suffix)) suffix++;
        return base + suffix;
    }

    private String uniqueEmployeeId(String base) {
        if (workerRepository.findByEmployeeId(base).isEmpty()) return base;
        int suffix = 2;
        while (workerRepository.findByEmployeeId(base + "-" + suffix).isPresent()) suffix++;
        return base + "-" + suffix;
    }

    private Branch createBranch(Organization organization, Biz biz, String name, String city, String area, int index) {
        Branch branch = new Branch();
        branch.setOrganization(organization);
        branch.setName(name);
        branch.setState(biz.state());
        branch.setCity(city);
        branch.setPincode("6000" + (10 + index));
        branch.setCategory(biz.category());
        branch.setOrganizationType(biz.subCategory());
        branch.setLocation(city + ", " + biz.state());
        branch.setAddress(index + "/" + (12 + index) + ", " + area + ", " + city + " - 6000" + (10 + index));
        branch.setPhone("+91-44-2" + (3000000 + index));
        String code = biz.prefix() + "-B" + index;
        if (branchRepository.existsByBranchCode(code)) {
            code = code + "-" + (System.currentTimeMillis() % 10000);
        }
        branch.setBranchCode(code);
        return branchRepository.save(branch);
    }

    private Supplier findOrCreateSupplier(Organization organization, String name, int index) {
        return supplierRepository.findByOrganizationIdOrderByNameAsc(organization.getId()).stream()
                .filter(s -> s.getName().equalsIgnoreCase(name))
                .findFirst()
                .orElseGet(() -> {
                    Supplier supplier = new Supplier();
                    supplier.setOrganization(organization);
                    supplier.setName(name);
                    supplier.setContactPerson("Contact " + (index + 1));
                    supplier.setPhone("+91-98" + String.format("%08d", Math.abs((name + index).hashCode()) % 100_000_000));
                    supplier.setEmail("orders@" + name.toLowerCase().replaceAll("[^a-z0-9]", "") + ".in");
                    supplier.setCategory("General");
                    supplier.setPaymentTerms(index % 2 == 0 ? "NET_30" : "NET_15");
                    supplier.setActive(true);
                    return supplierRepository.save(supplier);
                });
    }

    private List<Shift> ensureShifts(Branch branch) {
        List<Shift> existing = shiftRepository.findByBranchId(branch.getId());
        if (existing.size() >= 3) return existing;
        List<Shift> shifts = new ArrayList<>(existing);
        addShiftIfMissing(shifts, branch, "Morning Shift", LocalTime.of(6, 0), LocalTime.of(14, 0));
        addShiftIfMissing(shifts, branch, "Afternoon Shift", LocalTime.of(14, 0), LocalTime.of(22, 0));
        addShiftIfMissing(shifts, branch, "Evening Shift", LocalTime.of(16, 0), LocalTime.of(23, 0));
        return shifts;
    }

    private void addShiftIfMissing(List<Shift> shifts, Branch branch, String name,
                                   LocalTime start, LocalTime end) {
        if (shifts.stream().anyMatch(s -> s.getName().equalsIgnoreCase(name))) return;
        Shift shift = new Shift();
        shift.setBranch(branch);
        shift.setName(name);
        shift.setStartTime(start);
        shift.setEndTime(end);
        shift.setDescription(name + " for " + branch.getName());
        shifts.add(shiftRepository.save(shift));
    }

    private List<Product> ensureProducts(Branch branch, Biz biz) {
        List<Product> existing = productRepository.findByBranchId(branch.getId());
        List<Product> products = new ArrayList<>();
        for (int i = 0; i < biz.products().size(); i++) {
            Item item = biz.products().get(i);
            Product product = existing.stream()
                    .filter(p -> p.getName().equalsIgnoreCase(item.name())
                            && Objects.equals(p.getSize(), item.size())
                            && Objects.equals(p.getColor(), item.color()))
                    .findFirst().orElse(null);
            if (product == null) {
                product = new Product();
                product.setBranch(branch);
                product.setName(item.name());
                product.setCategory(item.category());
                product.setPrice(item.price());
                product.setDescription(item.category() + " - " + biz.subCategory());
                product.setSku(biz.prefix() + "-P" + String.format("%03d", i + 1)
                        + (item.size() != null ? "-" + item.size() : ""));
                product.setBarcode("89" + String.format("%011d", Math.abs((biz.prefix() + i).hashCode()) % 100_000_000_000L));
                product.setBrand(biz.name());
                product.setSize(item.size());
                product.setColor(item.color());
                product.setWarrantyMonths("City Electronics".equals(biz.name()) ? 12 : null);
                product.setSerialTracked("City Electronics".equals(biz.name()));
                product.setActive(true);
                product = productRepository.save(product);
            }
            products.add(product);
        }
        return products;
    }

    private List<Inventory> ensureProductInventory(Branch branch, Biz biz, List<Product> products,
                                                   List<Supplier> suppliers, Random random, LocalDate today) {
        List<Inventory> existing = inventoryRepository.findByBranchId(branch.getId());
        List<Inventory> result = new ArrayList<>();
        for (int i = 0; i < products.size(); i++) {
            Product product = products.get(i);
            Item item = biz.products().get(i);
            Inventory inventory = existing.stream()
                    .filter(inv -> inv.getName().equalsIgnoreCase(product.getName())
                            && inv.getSku() != null && inv.getSku().startsWith(product.getSku() + "-"))
                    .findFirst().orElse(null);
            if (inventory == null) {
                inventory = new Inventory();
                inventory.setBranch(branch);
                inventory.setName(product.getName());
                inventory.setCategory(Inventory.InventoryCategory.FINISHED_GOOD);
                inventory.setQuantity(BigDecimal.ZERO);
                inventory.setUnit(item.unit());
                inventory.setMinimumStockLevel(BigDecimal.valueOf(item.minimum()));
                inventory.setMaximumStockLevel(BigDecimal.valueOf(item.minimum() * 6L));
                inventory.setPrice(item.price());
                inventory.setPurchasePrice(item.cost());
                inventory.setSku(product.getSku() + "-" + branch.getId());
                inventory.setSupplier(suppliers.isEmpty() ? null
                        : suppliers.get(i % suppliers.size()).getName());
                inventory.setSupplierId(suppliers.isEmpty() ? null
                        : suppliers.get(i % suppliers.size()).getId());
                inventory.setBatchNumber(biz.prefix() + "-B" + today.getYear() + "-" + (i + 1));
                if (item.perishable()) {
                    inventory.setExpiryDate(today.plusDays(random.nextInt(26) - 2));
                }
                inventory.setLastUpdated(LocalDateTime.now());
                inventory = inventoryRepository.save(inventory);
            }
            result.add(inventory);
        }
        return result;
    }

    private List<Inventory> ensureMaterialInventory(Branch branch, Biz biz, List<Supplier> suppliers,
                                                    Random random, LocalDate today) {
        List<Inventory> existing = inventoryRepository.findByBranchId(branch.getId());
        List<Inventory> result = new ArrayList<>();
        for (int i = 0; i < biz.materials().size(); i++) {
            Item item = biz.materials().get(i);
            Inventory inventory = existing.stream()
                    .filter(inv -> inv.getName().equalsIgnoreCase(item.name())
                            && inv.getCategory() == Inventory.InventoryCategory.RAW_MATERIAL)
                    .findFirst().orElse(null);
            if (inventory == null) {
                inventory = new Inventory();
                inventory.setBranch(branch);
                inventory.setName(item.name());
                inventory.setCategory("SUPPLY".equals(item.category())
                        ? Inventory.InventoryCategory.SUPPLY : Inventory.InventoryCategory.RAW_MATERIAL);
                inventory.setQuantity(BigDecimal.ZERO);
                inventory.setUnit(item.unit());
                inventory.setMinimumStockLevel(BigDecimal.valueOf(item.minimum()));
                inventory.setMaximumStockLevel(BigDecimal.valueOf(item.minimum() * 5L));
                inventory.setPrice(item.cost());
                inventory.setPurchasePrice(item.cost());
                inventory.setSku(biz.prefix() + "-M" + String.format("%03d", i + 1));
                inventory.setSupplier(suppliers.isEmpty() ? null
                        : suppliers.get(i % suppliers.size()).getName());
                inventory.setSupplierId(suppliers.isEmpty() ? null
                        : suppliers.get(i % suppliers.size()).getId());
                inventory.setBatchNumber(biz.prefix() + "-M" + today.getYear() + "-" + (i + 1));
                if (item.perishable()) {
                    inventory.setExpiryDate(today.plusDays(random.nextInt(20) + 1));
                }
                inventory.setLastUpdated(LocalDateTime.now());
                inventory = inventoryRepository.save(inventory);
            }
            result.add(inventory);
        }
        return result;
    }

    private void ensureRecipes(Biz biz, List<Product> products, List<Inventory> materials) {
        if (materials.isEmpty() || products.isEmpty()) return;
        if (!"RESTAURANTS".equals(biz.category())) return;
        int recipeCount = Math.min(4, products.size());
        for (int i = 0; i < recipeCount; i++) {
            Product product = products.get(i);
            for (int m = 0; m < 3 && m < materials.size(); m++) {
                Inventory material = materials.get((i + m) % materials.size());
                String ingredient = material.getName();
                boolean exists = recipeItemRepository.findAll().stream()
                        .anyMatch(r -> r.getProduct() != null && r.getProduct().getId().equals(product.getId())
                                && r.getIngredientName() != null
                                && r.getIngredientName().equalsIgnoreCase(ingredient));
                if (exists) continue;
                RecipeItem recipe = new RecipeItem();
                recipe.setProduct(product);
                recipe.setInventoryItem(material);
                recipe.setIngredientName(ingredient);
                recipe.setQuantityPerUnit(BigDecimal.valueOf(0.1 + m * 0.05).setScale(2, RoundingMode.HALF_UP));
                recipe.setUnit(material.getUnit());
                recipeItemRepository.save(recipe);
            }
        }
    }

    private String designationFor(Biz biz, int index) {
        if ("RESTAURANTS".equals(biz.category())) {
            return switch (index % 3) {
                case 0 -> "CHEF";
                case 1 -> "WAITER";
                default -> "CASHIER";
            };
        }
        if ("Bakery Shop".equals(biz.subCategory())) {
            return switch (index % 3) {
                case 0 -> "BAKER";
                case 1 -> "SALES_EXECUTIVE";
                default -> "INVENTORY_WORKER";
            };
        }
        return switch (index % 3) {
            case 0 -> "SALES_EXECUTIVE";
            case 1 -> "INVENTORY_WORKER";
            default -> "CASHIER";
        };
    }

    private void createTransaction(Inventory inventory, Branch branch,
                                   InventoryTransaction.TransactionType type, BigDecimal quantity,
                                   BigDecimal previous, BigDecimal next, String notes, LocalDateTime at) {
        InventoryTransaction tx = new InventoryTransaction();
        tx.setInventory(inventory);
        tx.setBranch(branch);
        tx.setTransactionType(type);
        tx.setQuantity(quantity);
        tx.setPreviousQuantity(previous);
        tx.setNewQuantity(next);
        tx.setNotes(notes);
        tx.setCreatedAt(at);
        transactionRepository.save(tx);
    }

    // ---------------------------------------------------------------- history

    private void seedAttendance(Branch branch, List<Worker> workers, List<Shift> shifts,
                                Random random, LocalDate today) {
        for (int d = 29; d >= 0; d--) {
            LocalDate date = today.minusDays(d);
            boolean weekend = date.getDayOfWeek().getValue() >= 6;
            for (int w = 0; w < workers.size(); w++) {
                Worker worker = workers.get(w);
                if (attendanceRepository.findByWorkerIdAndDate(worker.getId(), date).isPresent()) continue;
                Shift shift = shifts.get((d + w) % shifts.size());
                if (weekend && random.nextInt(100) < 45) continue;

                int roll = random.nextInt(100);
                if (roll >= 90) continue;
                Attendance attendance = new Attendance();
                attendance.setWorker(worker);
                attendance.setBranch(branch);
                attendance.setDate(date);
                if (roll < 8) {
                    attendance.setStatus(Attendance.AttendanceStatus.ABSENT);
                } else {
                    LocalTime shiftStart = shift.getStartTime();
                    boolean late = roll < 22;
                    LocalTime checkIn = late
                            ? shiftStart.plusMinutes(15 + random.nextInt(30))
                            : shiftStart.minusMinutes(random.nextInt(10));
                    LocalTime checkOut = shift.getEndTime().minusMinutes(random.nextInt(15));
                    attendance.setCheckInTime(checkIn);
                    attendance.setCheckOutTime(checkOut);
                    attendance.setStatus(late ? Attendance.AttendanceStatus.LATE
                            : Attendance.AttendanceStatus.PRESENT);
                    if (roll > 84) {
                        attendance.setStatus(Attendance.AttendanceStatus.HALF_DAY);
                        attendance.setCheckOutTime(checkIn.plusHours(4));
                    }
                }
                attendanceRepository.save(attendance);
            }
            // shift rota for the last 30 days
            for (int w = 0; w < workers.size(); w++) {
                Worker worker = workers.get(w);
                if (!workerShiftRepository.findByWorkerIdAndDate(worker.getId(), date).isEmpty()) continue;
                Shift shift = shifts.get((d + w) % shifts.size());
                WorkerShift assignment = new WorkerShift();
                assignment.setWorker(worker);
                assignment.setShift(shift);
                assignment.setDate(date);
                workerShiftRepository.save(assignment);
            }
        }
    }

    private void seedTasks(Branch branch, List<Worker> workers, Admin admin, Biz biz,
                           Random random, LocalDate today) {
        List<Task> existing = taskRepository.findByBranchId(branch.getId());
        if (existing.size() >= 25) return;
        for (int i = 0; i < 38; i++) {
            Task task = new Task();
            task.setBranch(branch);
            task.setAssignedBy(admin);
            task.setAssignedTo(workers.get(random.nextInt(workers.size())));
            task.setTitle(biz.taskTitles().get(i % biz.taskTitles().size())
                    + (i >= biz.taskTitles().size() ? " - batch " + (i / biz.taskTitles().size() + 1) : ""));
            task.setDescription("Operational checklist item for " + biz.name() + ". Follow the standard procedure "
                    + "and record completion notes.");
            task.setPriority(Task.Priority.values()[random.nextInt(Task.Priority.values().length)]);
            int createdDaysAgo = 1 + random.nextInt(45);
            task.setCreatedAt(today.minusDays(createdDaysAgo).atTime(9 + random.nextInt(8), random.nextInt(60)));
            int dueOffset = random.nextInt(12) - 6;
            task.setDueDate(today.minusDays(createdDaysAgo).plusDays(3 + dueOffset));

            int roll = random.nextInt(100);
            if (roll < 48) {
                task.setStatus(Task.TaskStatus.COMPLETED);
                task.setProgress(100);
                task.setCompletedAt(task.getCreatedAt().plusDays(1 + random.nextInt(3)));
                task.setCompletionNotes("Completed by " + task.getAssignedTo().getUser().getName());
            } else if (roll < 65) {
                task.setStatus(Task.TaskStatus.PENDING);
                task.setProgress(0);
            } else if (roll < 80) {
                task.setStatus(Task.TaskStatus.IN_PROGRESS);
                task.setProgress(20 + random.nextInt(60));
                task.setStartedAt(task.getCreatedAt().plusHours(3));
            } else {
                task.setStatus(Task.TaskStatus.OVERDUE);
                task.setProgress(10 + random.nextInt(50));
            }
            taskRepository.save(task);
        }
    }

    private void seedExpenses(Branch branch, Biz biz, Random random, LocalDate start, LocalDate today) {
        List<Expense> existing = expenseRepository.findByBranchId(branch.getId());
        if (existing.size() >= 20) return;
        Expense.ExpenseCategory[] categories = {
                Expense.ExpenseCategory.INVENTORY, Expense.ExpenseCategory.SALARY,
                Expense.ExpenseCategory.TRANSPORT, Expense.ExpenseCategory.ELECTRICITY,
                Expense.ExpenseCategory.MAINTENANCE, Expense.ExpenseCategory.OTHER
        };
        for (int i = 0; i < 40; i++) {
            Expense expense = new Expense();
            expense.setBranch(branch);
            expense.setCategory(categories[random.nextInt(categories.length)]);
            LocalDate date = start.plusDays(random.nextInt(HISTORY_DAYS));
            expense.setExpenseDate(date);
            expense.setDescription(biz.expenseNotes().get(i % biz.expenseNotes().size()));
            expense.setAmount(switch (expense.getCategory()) {
                case SALARY -> BigDecimal.valueOf(45000 + random.nextInt(30000));
                case INVENTORY -> BigDecimal.valueOf(8000 + random.nextInt(22000));
                case ELECTRICITY -> BigDecimal.valueOf(4500 + random.nextInt(5000));
                case TRANSPORT -> BigDecimal.valueOf(1200 + random.nextInt(4000));
                case MAINTENANCE -> BigDecimal.valueOf(1500 + random.nextInt(6000));
                default -> BigDecimal.valueOf(500 + random.nextInt(3000));
            });
            expense.setCreatedBy(branch.getOrganization().getOwner().getId());
            expenseRepository.save(expense);
        }
    }

    private void seedLogistics(Branch branch, Biz biz, List<Supplier> suppliers,
                               Random random, LocalDate today) {
        List<Logistics> existing = logisticsRepository.findByBranchId(branch.getId());
        if (existing.size() >= 8) return;
        for (int i = 0; i < 15; i++) {
            Logistics shipment = new Logistics();
            shipment.setBranch(branch);
            Item item = biz.materials().isEmpty() ? biz.products().get(i % biz.products().size())
                    : biz.materials().get(i % biz.materials().size());
            shipment.setItemName(item.name());
            shipment.setSource(suppliers.isEmpty() ? "Supplier"
                    : suppliers.get(i % suppliers.size()).getName());
            shipment.setDestination(branch.getName());
            shipment.setQuantity(BigDecimal.valueOf(10 + random.nextInt(40)));
            shipment.setUnit(item.unit());
            shipment.setNotes("Delivery against purchase order");
            LocalDate expected = today.minusDays(random.nextInt(30) - 5);
            shipment.setExpectedDate(expected);
            int roll = random.nextInt(100);
            if (roll < 65) {
                shipment.setStatus(Logistics.LogisticsStatus.DELIVERED);
                shipment.setActualDate(expected.plusDays(random.nextInt(2)));
            } else if (roll < 85) {
                shipment.setStatus(Logistics.LogisticsStatus.IN_TRANSIT);
            } else {
                shipment.setStatus(Logistics.LogisticsStatus.PENDING);
            }
            shipment.setCreatedAt(expected.minusDays(2).atTime(8, 30));
            logisticsRepository.save(shipment);
        }
    }

    private void seedNotifications(Organization organization, List<Branch> branches,
                                   List<User> staff, int workerCount, Random random, Biz biz) {
        if (branches.isEmpty() || staff.isEmpty()) return;
        Notification.NotificationType[] types = {
                Notification.NotificationType.NEW_TASK, Notification.NotificationType.TASK_OVERDUE,
                Notification.NotificationType.LOW_STOCK, Notification.NotificationType.BILLING_UPDATE,
                Notification.NotificationType.ATTENDANCE_ISSUE, Notification.NotificationType.OTHER
        };
        for (int i = 0; i < 24; i++) {
            Notification notification = new Notification();
            notification.setUser(staff.get(random.nextInt(staff.size())));
            Branch branch = branches.get(random.nextInt(branches.size()));
            notification.setBranch(branch);
            Notification.NotificationType type = types[random.nextInt(types.length)];
            notification.setType(type);
            notification.setTitle(switch (type) {
                case NEW_TASK -> "New task assigned";
                case TASK_OVERDUE -> "Task overdue";
                case LOW_STOCK -> "Low stock alert";
                case BILLING_UPDATE -> "Sale recorded";
                case ATTENDANCE_ISSUE -> "Attendance needs review";
                default -> "Operational update";
            });
            notification.setMessage(biz.name() + " - " + switch (type) {
                case NEW_TASK -> "A new operational task was assigned to the team.";
                case TASK_OVERDUE -> "A task passed its due date and needs reassignment.";
                case LOW_STOCK -> "An inventory item dropped to its minimum stock level.";
                case BILLING_UPDATE -> "A new bill was settled at the counter.";
                case ATTENDANCE_ISSUE -> "A late arrival was recorded this morning.";
                default -> "Daily operations summary is available.";
            });
            notification.setIsRead(random.nextInt(100) < 55);
            notification.setCreatedAt(LocalDateTime.now().minusDays(random.nextInt(20))
                    .withHour(9 + random.nextInt(9)).withMinute(random.nextInt(60)));
            notificationRepository.save(notification);
        }
    }
}
