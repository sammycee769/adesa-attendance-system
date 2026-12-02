package com.adesa.attendance.vendor;

import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.adesa.attendance.employee.EmployeeRole;
import com.adesa.attendance.security.AuthenticatedEmployee;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

/** Grants within Vendor Management. These grants never change an employee's application role. */
@Component
public class VendorManagementAccess {

    private final Set<UUID> employeeIds;

    public VendorManagementAccess(@Value("${vendor.manager-employee-ids:}") String employeeIds) {
        this.employeeIds = Arrays.stream(employeeIds.split(","))
                .map(String::strip)
                .filter(value -> !value.isEmpty())
                .map(UUID::fromString)
                .collect(Collectors.toUnmodifiableSet());
    }

    public boolean canManage(UUID employeeId, EmployeeRole role) {
        return role == EmployeeRole.ADMIN || role == EmployeeRole.HR
                || (employeeId != null && employeeIds.contains(employeeId));
    }

    public boolean canManage(Authentication authentication) {
        return authentication != null && authentication.isAuthenticated()
                && authentication.getPrincipal() instanceof AuthenticatedEmployee employee
                && authentication.getAuthorities().stream()
                        .anyMatch(authority -> authority.getAuthority().equals("ROLE_" + employee.role().name()))
                && canManage(employee.employeeId(), employee.role());
    }
}
