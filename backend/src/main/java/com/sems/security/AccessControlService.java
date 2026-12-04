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
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Central authority for multi-tenant data isolation.
 *
 * Every controller that accepts an id taken from the client (branchId, workerId,
 * organizationId, taskId, billId ...) must resolve it through this service instead of
 * trusting the request. Owned isolation is derived from the authenticated principal:
 *  - OWNER  -> the organization they own (all of its branches)
 *  - ADMIN  -> the single branch they are assigned to
 *  - WORKER -> the single branch they are assigned to, and only their own records
 */
@Service
public class AccessControlService {

    private final UserRepository userRepository;
    private final OrganizationRepository organizationRepository;
    private final BranchRepository branchRepository;
    private final AdminRepository adminRepository;
    private final WorkerRepository workerRepository;

    public AccessControlService(UserRepository userRepository,
                                OrganizationRepository organizationRepository,
                                BranchRepository branchRepository,
                                AdminRepository adminRepository,
                                WorkerRepository workerRepository) {
        this.userRepository = userRepository;
        this.organizationRepository = organizationRepository;
        this.branchRepository = branchRepository;
        this.adminRepository = adminRepository;
        this.workerRepository = workerRepository;
    }

    public record Actor(User user,
                        Organization organization,
                        Branch branch,
                        Admin admin,
                        Worker worker) {
        public boolean isOwner() {
            return user != null && user.getRole() == User.Role.OWNER;
        }

        public boolean isAdmin() {
            return admin != null;
        }

        public boolean isWorker() {
            return worker != null;
        }

        public Long organizationId() {
            return organization != null ? organization.getId() : null;
        }

        public Long branchId() {
            return branch != null ? branch.getId() : null;
        }

        public Long userId() {
            return user != null ? user.getId() : null;
        }
    }

    public Long currentUserId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof UserPrincipal principal)) {
            throw new AccessDeniedException("Authentication is required");
        }
        return principal.getId();
    }

    public Actor current() {
        Long userId = currentUserId();
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new AccessDeniedException("Authenticated user no longer exists"));

        Admin admin = null;
        Worker worker = null;
        Organization organization = null;
        Branch branch = null;

        switch (user.getRole()) {
            case OWNER -> {
                List<Organization> owned = organizationRepository.findByOwnerId(user.getId());
                organization = owned.isEmpty() ? null : owned.get(0);
            }
            case ADMIN -> {
                admin = adminRepository.findByUserId(user.getId()).orElse(null);
                if (admin != null) {
                    branch = admin.getBranch();
                    if (branch != null) {
                        organization = branch.getOrganization();
                    }
                }
            }
            case WORKER -> {
                worker = workerRepository.findByUserId(user.getId()).orElse(null);
                if (worker != null) {
                    branch = worker.getBranch();
                    if (branch != null) {
                        organization = branch.getOrganization();
                    }
                }
            }
        }

        return new Actor(user, organization, branch, admin, worker);
    }

    public Organization requireOrganization() {
        Organization organization = current().organization();
        if (organization == null) {
            throw new AccessDeniedException("Your account is not linked to an organization");
        }
        return organization;
    }

    public Long requireOrganizationId() {
        return requireOrganization().getId();
    }

    public List<Branch> accessibleBranches() {
        Organization organization = requireOrganization();
        return branchRepository.findByOrganizationId(organization.getId());
    }

    /**
     * Resolves the effective branch filter for reads:
     * owners may pass null (all branches) or any branch of their organization,
     * admins/workers are always pinned to their own branch.
     */
    public List<Branch> resolveBranches(Long requestedBranchId) {
        Actor actor = current();
        if (actor.isOwner()) {
            List<Branch> branches = accessibleBranches();
            if (requestedBranchId == null) {
                return branches;
            }
            Branch branch = branchRepository.findById(requestedBranchId)
                    .orElseThrow(() -> new AccessDeniedException("Branch not found"));
            if (branch.getOrganization() == null
                    || !branch.getOrganization().getId().equals(actor.organizationId())) {
                throw new AccessDeniedException("You cannot access another organization's branch");
            }
            return List.of(branch);
        }

        if (actor.branch() == null) {
            throw new AccessDeniedException("Your account is not linked to a branch");
        }
        if (requestedBranchId != null && !requestedBranchId.equals(actor.branchId())) {
            throw new AccessDeniedException("You can only access your assigned branch");
        }
        return List.of(actor.branch());
    }

    /** Effective branch id for writes performed by admins/workers. */
    public Long requireWritableBranch(Long requestedBranchId) {
        Actor actor = current();
        if (actor.isWorker()) {
            return actor.branchId();
        }
        if (actor.isAdmin()) {
            if (requestedBranchId != null && !requestedBranchId.equals(actor.branchId())) {
                throw new AccessDeniedException("You can only manage your assigned branch");
            }
            return actor.branchId();
        }
        if (requestedBranchId == null) {
            throw new IllegalArgumentException("branchId is required");
        }
        checkBranch(requestedBranchId);
        return requestedBranchId;
    }

    public Branch checkBranch(Long branchId) {
        if (branchId == null) {
            throw new IllegalArgumentException("branchId is required");
        }
        Branch branch = branchRepository.findById(branchId)
                .orElseThrow(() -> new AccessDeniedException("Branch not found"));

        Actor actor = current();
        if (actor.organizationId() == null || branch.getOrganization() == null
                || !branch.getOrganization().getId().equals(actor.organizationId())) {
            throw new AccessDeniedException("You cannot access another organization's branch");
        }
        if (!actor.isOwner() && !branchId.equals(actor.branchId())) {
            throw new AccessDeniedException("You can only access your assigned branch");
        }
        return branch;
    }

    public Worker checkWorker(Long workerId) {
        Worker target = workerRepository.findById(workerId)
                .orElseThrow(() -> new AccessDeniedException("Worker not found"));
        Actor actor = current();
        if (actor.isWorker() && !workerId.equals(actor.worker().getId())) {
            throw new AccessDeniedException("Workers can only access their own records");
        }
        checkBranch(target.getBranch().getId());
        return target;
    }

    public Admin checkAdmin(Long adminId) {
        Admin target = adminRepository.findById(adminId)
                .orElseThrow(() -> new AccessDeniedException("Admin not found"));
        checkBranch(target.getBranch().getId());
        return target;
    }
}
