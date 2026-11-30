package com.credi.iam.interfaces.rest;

import com.credi.iam.application.AdminUserService;
import com.credi.iam.application.dto.AdminAccountRequestResponse;
import com.credi.iam.application.dto.AdminUserSummaryResponse;
import com.credi.iam.application.dto.ResetPasswordResponse;
import com.credi.iam.application.dto.ResolveAccountRequestPayload;
import com.credi.iam.application.dto.UpdateUserStatusRequest;
import com.credi.iam.domain.model.AccountRequestStatus;
import com.credi.iam.domain.model.AccountRequestType;
import com.credi.iam.domain.model.UserStatus;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * System Administrator REST controller for inspecting platform users, toggling account status,
 * and generating temporary passwords.
 */
@RestController
@RequestMapping("/api/admin/users")
public class AdminUserController {

    private final AdminUserService adminUserService;

    /**
     * Constructs the admin user management controller.
     *
     * @param adminUserService platform user management service
     */
    public AdminUserController(AdminUserService adminUserService) {
        this.adminUserService = Objects.requireNonNull(adminUserService, "AdminUserService must not be null.");
    }

    /**
     * Lists platform users optionally filtered by role, status, or search text with page slicing.
     *
     * @param role optional role filter
     * @param status optional user status filter
     * @param search optional search query parameter
     * @param q optional alias search parameter
     * @param page zero-based page index
     * @param size page size (1..100, default 30)
     * @return HTTP 200 list of matching platform users with pagination response headers
     */
    @GetMapping
    public ResponseEntity<List<AdminUserSummaryResponse>> listUsers(
            @RequestParam(required = false) String role,
            @RequestParam(required = false) UserStatus status,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "30") int size) {
        String effectiveSearch = search != null ? search : q;
        AdminUserService.PagedUsersResult result =
                adminUserService.listUsers(role, status, effectiveSearch, page, size);
        return ResponseEntity.ok()
                .header("X-Total-Count", String.valueOf(result.totalCount()))
                .header("X-Page", String.valueOf(result.page()))
                .header("X-Page-Size", String.valueOf(result.size()))
                .header("X-Total-Pages", String.valueOf(result.totalPages()))
                .body(result.items());
    }

    /**
     * Updates the operational status of a platform user.
     *
     * @param id target user UUID
     * @param request status update payload
     * @return HTTP 200 updated user summary
     */
    @PatchMapping("/{id}/status")
    public ResponseEntity<AdminUserSummaryResponse> updateUserStatus(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateUserStatusRequest request) {
        return ResponseEntity.ok(adminUserService.updateUserStatus(id, request.status()));
    }

    /**
     * Issues a new one-time temporary password for a platform user.
     *
     * @param id target user UUID
     * @return HTTP 200 containing the generated temporary password
     */
    @PostMapping("/{id}/reset-password")
    public ResponseEntity<ResetPasswordResponse> resetPassword(@PathVariable UUID id) {
        return ResponseEntity.ok(adminUserService.resetPassword(id));
    }

    /**
     * Lists trackable password recovery and account closure requests with optional type/status filters.
     *
     * @param type optional request type filter
     * @param status optional request status filter
     * @return HTTP 200 list of account requests ordered newest first
     */
    @GetMapping("/requests")
    public ResponseEntity<List<AdminAccountRequestResponse>> listAccountRequests(
            @RequestParam(required = false) AccountRequestType type,
            @RequestParam(required = false) AccountRequestStatus status) {
        return ResponseEntity.ok(adminUserService.listAccountRequests(type, status));
    }

    /**
     * Resolves a pending password recovery or account closure request.
     *
     * @param id account request UUID
     * @param payload target resolution status and note
     * @return HTTP 200 updated account request view
     */
    @PostMapping("/requests/{id}/resolve")
    public ResponseEntity<AdminAccountRequestResponse> resolveAccountRequest(
            @PathVariable UUID id,
            @Valid @RequestBody ResolveAccountRequestPayload payload) {
        return ResponseEntity.ok(adminUserService.resolveAccountRequest(id, payload));
    }
}
