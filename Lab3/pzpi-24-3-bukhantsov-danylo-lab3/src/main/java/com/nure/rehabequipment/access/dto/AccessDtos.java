package com.nure.rehabequipment.access.dto;

import jakarta.validation.constraints.*;

import java.time.Instant;

public final class AccessDtos {
    private AccessDtos() {}

    public record StaffView(
            Long id,
            String username,
            String displayName,
            Instant deactivatedAt,
            Instant createdAt,
            Instant updatedAt,
            long version) {}

    public record RoleView(Long id, String code, String nameUk, long version) {}

    public record PermissionView(Long id, String code, String nameUk, long version) {}

    public record StaffRoleView(
            Long staffAccountId, Long roleId, String code, Instant grantedAt, long version) {}

    public record RolePermissionView(Long roleId, Long permissionId, String code, long version) {}

    public record StaffCreate(
            @NotBlank @Size(max = 120) String username,
            @NotBlank @Size(min = 12, max = 256) String password,
            @NotBlank @Size(max = 160) String displayName) {}

    public record StaffEdit(@NotBlank @Size(max = 160) String displayName) {}

    public record RoleCreate(
            @NotBlank @Size(max = 48) String code, @NotBlank @Size(max = 100) String nameUk) {}

    public record PermissionCreate(
            @NotBlank @Size(max = 64) String code, @NotBlank @Size(max = 120) String nameUk) {}

    public record NameWrite(@NotBlank @Size(max = 120) String nameUk) {}

    public record Login(
            @NotBlank @Size(max = 120) String username,
            @NotBlank @Size(max = 1024) String password) {}

    public record Refresh(@NotBlank @Size(max = 512) String refreshToken) {}

    public record PasswordChange(
            @NotBlank @Size(max = 1024) String currentPassword,
            @NotBlank @Size(min = 12, max = 256) String newPassword) {}

    public record TokenPair(
            String accessToken, String refreshToken, String tokenType, long expiresIn) {}
}
