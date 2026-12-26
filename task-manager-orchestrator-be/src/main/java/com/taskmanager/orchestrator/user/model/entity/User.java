package com.taskmanager.orchestrator.user.model.entity;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "users")
public class User {
    @Id
    private UUID id;
    @Column(nullable = false, length = 50)
    private String username;
    @Column(nullable = false, length = 254)
    private String email;
    @Column(nullable = false, length = 150)
    private String fullname;
    @Column(name = "password_hash", nullable = false, length = 100)
    private String passwordHash;
    @Column(name = "phone_number", length = 32)
    private String phoneNumber;
    private String address;
    @Column(name = "is_active", nullable = false)
    private boolean active;
    @Column(name = "deactivated_at")
    private Instant deactivatedAt;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected User() { }

    public User(UUID id, String username, String email, String fullname, String passwordHash,
                String phoneNumber, String address, boolean active, Instant createdAt, Instant updatedAt) {
        this.id = id;
        this.username = username;
        this.email = email;
        this.fullname = fullname;
        this.passwordHash = passwordHash;
        this.phoneNumber = phoneNumber;
        this.address = address;
        this.active = active;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public UUID getId() { return id; }
    public String getUsername() { return username; }
    public String getEmail() { return email; }
    public String getFullname() { return fullname; }
    public String getPasswordHash() { return passwordHash; }
    public String getPhoneNumber() { return phoneNumber; }
    public String getAddress() { return address; }
    public boolean isActive() { return active; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void changePassword(String hash) { passwordHash = hash; }
    public void updateProfile(String name, String phone, String location) {
        fullname = name;
        phoneNumber = phone;
        address = location;
        updatedAt = Instant.now();
    }
    public void deactivate(Instant at) { active = false; deactivatedAt = at; updatedAt = at; }
}
