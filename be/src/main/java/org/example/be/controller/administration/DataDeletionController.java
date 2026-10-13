package org.example.be.controller.administration;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.example.be.dto.administration.AdminDtos.DeletionRequestCreate;
import org.example.be.dto.administration.AdminDtos.DeletionRequestResponse;
import org.example.be.service.administration.DataDeletionRequestService;
import org.example.be.auth.security.AuthenticatedUser;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Personal data deletion requests (Decree 13/2023) of the signed-in teacher or student. */
@RestController
@RequestMapping("/api/v1/account/deletion-requests")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('TEACHER', 'STUDENT')")
public class DataDeletionController {

    private final DataDeletionRequestService deletionService;

    /** GET /api/v1/account/deletion-requests — teacher or student; own requests, newest first. */
    @GetMapping
    public List<DeletionRequestResponse> mine() {
        return deletionService.mine(AuthenticatedUser.currentUserId());
    }

    /** POST /api/v1/account/deletion-requests — teacher or student; asks the admin to delete the account (one open). */
    @PostMapping
    public DeletionRequestResponse submit(@Valid @RequestBody DeletionRequestCreate request) {
        return deletionService.submit(AuthenticatedUser.currentUserId(), request.reason());
    }

    /** POST /api/v1/account/deletion-requests/{requestId}/cancel — owner only; withdraws a request not yet started. */
    @PostMapping("/{requestId}/cancel")
    public DeletionRequestResponse cancel(@PathVariable Long requestId) {
        return deletionService.cancel(AuthenticatedUser.currentUserId(), requestId);
    }
}
