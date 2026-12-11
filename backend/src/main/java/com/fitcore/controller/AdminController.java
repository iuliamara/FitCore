package com.fitcore.controller;

import com.fitcore.dto.account.AdminUserResponse;
import com.fitcore.dto.business.AdminDashboardResponse;
import com.fitcore.service.AdminService;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin")
public class AdminController {
    private final AdminService service;
    public AdminController(AdminService service) { this.service = service; }
    @GetMapping("/users") public ResponseEntity<List<AdminUserResponse>> users() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.users());
    }
    @GetMapping("/dashboard") public ResponseEntity<AdminDashboardResponse> dashboard() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.dashboard());
    }
}
