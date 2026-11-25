package com.fitcore.controller;

import com.fitcore.model.User;
import com.fitcore.model.Client;
import com.fitcore.service.AuthService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
@CrossOrigin(origins = "http://localhost:5173") 
public class AuthController {

    @Autowired
    private AuthService authService;

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody User loginRequest) {
        try {
            User user = authService.login(loginRequest.getEmail(), loginRequest.getParola(), loginRequest.getRol());
            return ResponseEntity.ok(user);
        } catch (Exception e) {
            return ResponseEntity.status(401).body(e.getMessage());
        }
    }

    @PostMapping("/signup")
    public ResponseEntity<?> signup(@RequestBody Client client) {
        try {
            User nouClient = authService.registerClient(client);
            return ResponseEntity.ok(nouClient);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    @PutMapping("/update-profile")
    public ResponseEntity<?> updateProfile(@RequestBody Client clientDetails) { 
        try {
            User updatedUser = authService.registerClient(clientDetails); 
            return ResponseEntity.ok(updatedUser);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Eroare la actualizarea profilului.");
        }
    }
}