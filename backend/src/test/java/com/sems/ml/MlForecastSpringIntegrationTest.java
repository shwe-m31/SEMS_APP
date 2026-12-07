package com.sems.ml;

import com.sems.entity.Branch;
import com.sems.entity.Organization;
import com.sems.entity.Sales;
import com.sems.entity.User;
import com.sems.repository.BranchRepository;
import com.sems.repository.OrganizationRepository;
import com.sems.repository.SalesRepository;
import com.sems.repository.UserRepository;
import com.sems.security.UserPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.LocalDate;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class MlForecastSpringIntegrationTest {

    @TempDir
    static Path mlStorageDir;

    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url",
                () -> "jdbc:h2:mem:sems_ml_test;MODE=MySQL;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE");
        registry.add("spring.datasource.driver-class-name", () -> "org.h2.Driver");
        registry.add("spring.datasource.username", () -> "sa");
        registry.add("spring.datasource.password", () -> "");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "create-drop");
        registry.add("sems.demo.seed", () -> "false");
        registry.add("sems.ml.storage-dir", () -> mlStorageDir.toString());
        registry.add("sems.ml.sales-forecast.scheduling-enabled", () -> "false");
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;
    @Autowired
    private OrganizationRepository organizationRepository;
    @Autowired
    private BranchRepository branchRepository;
    @Autowired
    private SalesRepository salesRepository;

    private User ownerUser;
    private User workerUser;
    private Branch branch;

    @BeforeEach
    void setUp() {
        ownerUser = new User();
        ownerUser.setUsername("ml_owner");
        ownerUser.setEmail("ml_owner@test.local");
        ownerUser.setPassword("encoded");
        ownerUser.setName("ML Owner");
        ownerUser.setRole(User.Role.OWNER);
        ownerUser = userRepository.save(ownerUser);

        workerUser = new User();
        workerUser.setUsername("ml_worker");
        workerUser.setEmail("ml_worker@test.local");
        workerUser.setPassword("encoded");
        workerUser.setName("ML Worker");
        workerUser.setRole(User.Role.WORKER);
        workerUser = userRepository.save(workerUser);

        Organization org = new Organization();
        org.setOwner(ownerUser);
        org.setName("ML Retail Org");
        org.setType(Organization.OrganizationType.MEDIUM);
        org.setIndustryType(Organization.IndustryType.FOOD_RETAIL);
        org = organizationRepository.save(org);

        branch = new Branch();
        branch.setOrganization(org);
        branch.setName("Downtown Store");
        branch.setBranchCode("ML-001");
        branch = branchRepository.save(branch);

        LocalDate yesterday = LocalDate.now().minusDays(1);
        for (int i = 0; i < 65; i++) {
            LocalDate d = yesterday.minusDays(64 - i);
            double rev = (d.getDayOfWeek() == DayOfWeek.SATURDAY || d.getDayOfWeek() == DayOfWeek.SUNDAY)
                    ? 16000.0 + i * 20
                    : 9500.0 + i * 20;
            Sales sale = new Sales();
            sale.setBranch(branch);
            sale.setSaleDate(d);
            sale.setProductName("Item A");
            sale.setQuantity(BigDecimal.valueOf(4));
            sale.setAmount(BigDecimal.valueOf(rev));
            salesRepository.save(sale);
        }
    }

    private void authenticate(User user) {
        UserPrincipal principal = UserPrincipal.create(user);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));
    }

    @Test
    void ownerCanTrainAndFetchMlForecastAndExistingInsights() throws Exception {
        authenticate(ownerUser);

        mockMvc.perform(post("/api/ai/ml/train").param("branchId", branch.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalBranchesProcessed").value(1))
                .andExpect(jsonPath("$.results[0].status").value("APPROVED"));

        mockMvc.perform(get("/api/ai/ml/sales-forecast").param("branchId", branch.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(true))
                .andExpect(jsonPath("$.predictionMethod").value("TRIBUO_RANDOM_FOREST_REGRESSION"))
                .andExpect(jsonPath("$.forecasts.length()").value(7));

        mockMvc.perform(get("/api/ai/ml/model-status").param("branchId", branch.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.branches[0].modelAvailable").value(true));

        mockMvc.perform(get("/api/ai/ml/model-metrics").param("branchId", branch.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.branches[0].evaluation.mae").exists());

        mockMvc.perform(get("/api/ai/insights").param("branchId", branch.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.salesIntelligence").exists());
    }

    @Test
    void workerIsForbiddenFromMlEndpoints() throws Exception {
        authenticate(workerUser);

        mockMvc.perform(get("/api/ai/ml/sales-forecast"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/ai/ml/train"))
                .andExpect(status().isForbidden());
    }
}
