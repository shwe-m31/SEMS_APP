package com.sems.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class JwtResponse {
    private String token;
    private String type = "Bearer";
    private Long id;
    private String username;
    private String email;
    private String name;
    private String role;
    private Long branchId;
    private String branchCode;
    private String branchName;
    private Long adminId;
    private Long workerId;
    private String employeeId;
    private Long organizationId;
    private String organizationName;
    private Boolean mustChangePassword = false;
    private String category;
    private String subCategory;

    public JwtResponse(String token, String type, Long id, String email, String name, String role) {
        this.token = token;
        this.type = type;
        this.id = id;
        this.email = email;
        this.name = name;
        this.role = role;
    }

    public JwtResponse(String token, String type, Long id, String email, String name, String role,
                       Long branchId, Long adminId, Long workerId, Long organizationId) {
        this.token = token;
        this.type = type;
        this.id = id;
        this.email = email;
        this.name = name;
        this.role = role;
        this.branchId = branchId;
        this.adminId = adminId;
        this.workerId = workerId;
        this.organizationId = organizationId;
    }

    public JwtResponse(String token, String type, Long id, String username, String email, String name,
                       String role, Long branchId, String branchCode, String branchName, Long adminId,
                       Long workerId, String employeeId, Long organizationId, String organizationName,
                       Boolean mustChangePassword) {
        this.token = token;
        this.type = type;
        this.id = id;
        this.username = username;
        this.email = email;
        this.name = name;
        this.role = role;
        this.branchId = branchId;
        this.branchCode = branchCode;
        this.branchName = branchName;
        this.adminId = adminId;
        this.workerId = workerId;
        this.employeeId = employeeId;
        this.organizationId = organizationId;
        this.organizationName = organizationName;
        this.mustChangePassword = mustChangePassword;
    }
}
