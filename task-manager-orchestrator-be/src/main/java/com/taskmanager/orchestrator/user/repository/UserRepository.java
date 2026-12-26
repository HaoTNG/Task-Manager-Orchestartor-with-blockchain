package com.taskmanager.orchestrator.user.repository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.taskmanager.orchestrator.user.model.entity.User;

public interface UserRepository extends JpaRepository<User, UUID> {
    @Query("select u from User u where lower(u.username) = lower(:identifier) or lower(u.email) = lower(:identifier)")
    Optional<User> findByIdentifier(@Param("identifier") String identifier);

    Optional<User> findByIdAndActiveTrue(UUID id);

    @Query("select count(u) > 0 from User u where lower(u.username) = lower(:username) or lower(u.email) = lower(:email)")
    boolean existsByUsernameOrEmail(@Param("username") String username, @Param("email") String email);
}
