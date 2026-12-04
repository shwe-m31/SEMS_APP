package com.sems.security;

import com.sems.entity.Admin;
import com.sems.entity.Branch;
import com.sems.entity.Organization;
import com.sems.entity.User;
import com.sems.entity.Worker;
import com.sems.repository.AdminRepository;
import com.sems.repository.BranchRepository;
import com.sems.repository.OrganizationRepository;
import com.sems.repository.UserRepository;
import com.sems.repository.WorkerRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccessControlServiceTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private OrganizationRepository organizationRepository;
    @Mock
    private BranchRepository branchRepository;
    @Mock
    private AdminRepository adminRepository;
    @Mock
    private WorkerRepository workerRepository;

    private AccessControlService accessControl;

    @BeforeEach
    void setUp() {
        accessControl = new AccessControlService(userRepository, organizationRepository,
                branchRepository, adminRepository, workerRepository);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private void authenticate(User user) {
        UserPrincipal principal = UserPrincipal.create(user);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));
    }

    private Organization organization(Long id, String name) {
        Organization organization = new Organization();
        organization.setId(id);
        organization.setName(name);
        return organization;
    }

    private Branch branch(Long id, String name, Organization organization) {
        Branch branch = new Branch();
        branch.setId(id);
        branch.setName(name);
        branch.setOrganization(organization);
        return branch;
    }

    private User user(Long id, User.Role role, String email) {
        User user = new User();
        user.setId(id);
        user.setName("Test " + role);
        user.setEmail(email);
        user.setUsername(email);
        user.setPassword("$2a$10$notarealhash");
        user.setRole(role);
        return user;
    }

    @Test
    void adminIsPinnedToOwnBranch() {
        Organization org = organization(1L, "Hello World Bakery");
        Branch own = branch(10L, "Main Branch", org);
        User adminUser = user(100L, User.Role.ADMIN, "manager1@helloworldbakery.in");
        Admin admin = new Admin();
        admin.setId(5L);
        admin.setUser(adminUser);
        admin.setBranch(own);

        when(userRepository.findById(100L)).thenReturn(Optional.of(adminUser));
        when(adminRepository.findByUserId(100L)).thenReturn(Optional.of(admin));
        authenticate(adminUser);

        assertEquals(List.of(own), accessControl.resolveBranches(null));
        assertEquals(10L, accessControl.requireWritableBranch(null));

        assertThrows(AccessDeniedException.class, () -> accessControl.resolveBranches(11L));
        assertThrows(AccessDeniedException.class, () -> accessControl.requireWritableBranch(11L));
    }

    @Test
    void ownerCannotReadAnotherOrganizationsBranch() {
        Organization ownOrg = organization(1L, "Hello World Bakery");
        Organization foreignOrg = organization(2L, "Spice Garden");
        Branch ownBranch = branch(10L, "Main Branch", ownOrg);
        Branch foreignBranch = branch(20L, "Spice Garden Main", foreignOrg);
        User owner = user(200L, User.Role.OWNER, "owner@helloworldbakery.in");

        when(userRepository.findById(200L)).thenReturn(Optional.of(owner));
        when(organizationRepository.findByOwnerId(200L)).thenReturn(List.of(ownOrg));
        when(branchRepository.findByOrganizationId(1L)).thenReturn(List.of(ownBranch));
        when(branchRepository.findById(20L)).thenReturn(Optional.of(foreignBranch));
        authenticate(owner);

        assertEquals(List.of(ownBranch), accessControl.resolveBranches(null));
        assertThrows(AccessDeniedException.class, () -> accessControl.resolveBranches(20L));
        assertThrows(AccessDeniedException.class, () -> accessControl.checkBranch(20L));
    }

    @Test
    void workerCannotAccessAnotherWorkersRecord() {
        Organization org = organization(1L, "Hello World Bakery");
        Branch branch = branch(10L, "Main Branch", org);
        User actorUser = user(300L, User.Role.WORKER, "worker1@helloworldbakery.in");
        Worker actor = new Worker();
        actor.setId(30L);
        actor.setUser(actorUser);
        actor.setBranch(branch);

        Worker colleague = new Worker();
        colleague.setId(31L);
        colleague.setBranch(branch);

        when(userRepository.findById(300L)).thenReturn(Optional.of(actorUser));
        when(workerRepository.findByUserId(300L)).thenReturn(Optional.of(actor));
        when(workerRepository.findById(30L)).thenReturn(Optional.of(actor));
        when(workerRepository.findById(31L)).thenReturn(Optional.of(colleague));
        when(branchRepository.findById(10L)).thenReturn(Optional.of(branch));
        authenticate(actorUser);

        assertEquals(actor, accessControl.checkWorker(30L));
        assertThrows(AccessDeniedException.class, () -> accessControl.checkWorker(31L));
    }
}
